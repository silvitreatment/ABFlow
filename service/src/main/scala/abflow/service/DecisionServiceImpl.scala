package abflow.service

import abflow.config.DecisionConfig
import abflow.domain.*
import abflow.repository.{StrategyExecutionRepository, StrategyScriptError, StrategySession}
import zio.*
import zio.json.*
import zio.json.ast.Json

import java.util.UUID

final class DecisionServiceImpl private (
    registry: StrategyRegistry,
    executor: StrategyExecutionRepository,
    dco: Dco,
    shadowJobs: ShadowJobs,
    cutoff: CutoffService,
    config: DecisionConfig
) extends DecisionService:
  import DecisionService.Fallback
  import DecisionServiceImpl.*
  import ShadowResultJson.given

  def select(context: RequestContext, requestId: UUID): UIO[Selection] =
    for
      prepared <- prepare(context, requestId, Vector.empty)
      (strategies, request) = prepared
      candidates = predicates(strategies.in(StrategyMode.Enabled))
      active <- withinDeadline(requestId)(choose(candidates, request)).map(_.flatten)
      _ <- shadow(strategies.in(StrategyMode.Shadow), request) { strategy =>
        choose(predicates(Vector(strategy)), request)
          .map(_.map(_.products.toJson).getOrElse("no selection"))
      }
    yield active.getOrElse(Selection(Fallback, context.products.map(SelectedProduct(_))))

  def process(
      strategyId: String,
      context: RequestContext,
      requestId: UUID,
      offers: Vector[Offer]
  ): IO[DecisionError, Processing] =
    for
      _ <- ZIO.fail(DecisionError.MissingStrategyId).when(strategyId.trim.isEmpty)
      _ <- ZIO.fail(DecisionError.TooManyOffers(config.maxOffers)).when(offers.size > config.maxOffers)
      _ <- ZIO.fail(DecisionError.EmptyOfferId).when(offers.exists(_.id.trim.isEmpty))
      _ <- ZIO.fail(DecisionError.DuplicateOfferId).when(offers.map(_.id).distinct.size != offers.size)
      prepared <- prepare(context, requestId, offers)
      (strategies, request) = prepared
      selected = strategies.in(StrategyMode.Enabled).find(_.ref.id == strategyId)
      result <- ZIO.foreach(selected) { strategy =>
        withinDeadline(requestId)(recover(strategy)(executor.run(request)(processWith(_, strategy, offers))))
          .map(_.flatten)
      }
      _ <- shadow(strategies.in(StrategyMode.Shadow), request) { strategy =>
        executor.run(request)(processWith(_, strategy, offers)).map { processing =>
          processing.decisions.values.toVector.sortBy(_.offerId).map { change =>
            ShadowOffer(change.offerId, change.status.map(_.toString), change.order, change.rejectReason)
          }.toJson
        }
      }
    yield result.flatten.getOrElse(Processing(Fallback, Map.empty))

  private def prepare(
      context: RequestContext,
      requestId: UUID,
      offers: Vector[Offer]
  ): UIO[(StrategySnapshot, RequestData)] =
    for
      strategies <- registry.current.orElseSucceed(StrategySnapshot(Vector.empty))
      keys = strategies.strategies.flatMap(_.dcoKeys).toSet
      dcoResults <- dco.resolve(context, keys).catchAll(error =>
        ZIO.logWarning(s"DCO request failed: ${errorSummary(error)}").as(Json.Obj())
      )
      resolved <- if strategies.strategies.isEmpty then ZIO.succeed(offers) else cutoff.resolve(context, offers)
    yield strategies -> RequestData(requestId, context, resolved, dcoResults)

  private def choose(
      candidates: List[(Strategy, StrategyScript)],
      request: RequestData
  ): UIO[Option[Selection]] =
    candidates match
      case Nil => ZIO.none
      case (strategy, predicate) :: remaining =>
        recover(strategy) {
          executor.run(request) { session =>
            session.isApplicable(predicate).flatMap { applicable =>
              if applicable then selectProducts(session, strategy, request.context.products).asSome
              else ZIO.none
            }
          }
        }.flatMap { result =>
          result.flatten match
            case selection @ Some(_) => ZIO.succeed(selection)
            case None => choose(remaining, request)
        }

  private def selectProducts(
      session: StrategySession,
      strategy: Strategy,
      products: Vector[ProductType]
  ): Task[Selection] =
    val scripts = strategy.scripts.filter(_.kind == ScriptType.PRODUCT_SELECTION)
    ZIO.foreach(scripts) { script =>
      session.selectProducts(script, config.maxProductRows)
    }.map { results =>
      val selected = results.flatten.filter(product => products.contains(product.productType)).distinct
      Selection(strategy.ref, selected)
    }

  private def processWith(session: StrategySession, strategy: Strategy, offers: Vector[Offer]): Task[Processing] =
    val offerIds = offers.map(_.id).toSet
    val scripts = strategy.scripts.filter(_.kind == ScriptType.OFFER_PROCESSING)
    ZIO.foldLeft(scripts)(Map.empty[String, OfferDecision]) { (decisions, script) =>
      for
        changes <- session.processOffers(script, offers.size)
        _ <- ZIO.foreachDiscard(changes) { change =>
          ZIO.fail(StrategyScriptError(script, "unknown offer ID")).unless(offerIds(change.offerId)) *>
            ZIO.fail(StrategyScriptError(script, "reject_reason requires REJ status"))
              .when(change.rejectReason.nonEmpty && !change.status.contains(OfferStatus.REJ))
        }
        _ <- ZIO.fail(StrategyScriptError(script, "duplicate offer IDs")).when(changes.map(_.offerId).distinct.size != changes.size)
        _ <- session.updateOffers(changes)
      yield decisions ++ changes.map(change => change.offerId -> change)
    }.map(Processing(strategy.ref, _))

  private def shadow(
      strategies: Vector[Strategy],
      request: RequestData
  )(evaluate: Strategy => Task[String]): UIO[Unit] =
    ZIO.foreachDiscard(strategies) { strategy =>
      shadowJobs.submit {
        ZIO.logAnnotate("requestId", request.id.toString) {
          withinDeadline(request.id)(evaluate(strategy)
            .flatMap(result => ZIO.logInfo(s"Shadow strategy ${label(strategy)} result: $result"))
            .catchAll(error => ZIO.logWarning(s"Shadow strategy ${label(strategy)} failed: ${errorSummary(error)}"))).unit
        }
      }
    }

  private def withinDeadline[A](requestId: UUID)(effect: UIO[A]): UIO[Option[A]] =
    ZIO.logAnnotate("requestId", requestId.toString) {
      effect.disconnect.timeout(config.timeout).tap(result =>
        ZIO.logWarning("Strategy execution deadline exceeded").when(result.isEmpty)
      )
    }

  private def recover[A](strategy: Strategy)(effect: Task[A]): UIO[Option[A]] =
    effect.asSome.catchAll(error =>
      ZIO.logWarning(s"Strategy ${label(strategy)} evaluation failed: ${errorSummary(error)}").as(None)
    )

object DecisionServiceImpl:
  val layer: URLayer[StrategyRegistry & StrategyExecutionRepository & Dco & ShadowJobs & CutoffService & DecisionConfig, DecisionService] =
    ZLayer.fromFunction(new DecisionServiceImpl(_, _, _, _, _, _))

  private final case class ShadowOffer(
      offerId: String,
      status: Option[String],
      order: Option[Int],
      rejectReason: Option[String]
  ) derives JsonEncoder

  private def errorSummary(error: Throwable): String =
    error match
      case failure: StrategyScriptError => failure.getMessage
      case _ => error.getClass.getSimpleName

  private def label(strategy: Strategy): String = s"${strategy.ref.id}@${strategy.ref.version}"

  private def predicates(strategies: Vector[Strategy]): List[(Strategy, StrategyScript)] =
    strategies.flatMap { strategy =>
      strategy.scripts.filter(_.kind == ScriptType.IS_APPLICABLE).map(strategy -> _)
    }.sortBy { (strategy, script) =>
      (script.createdAt.toInstant, strategy.ref.id, script.executionOrder, script.file)
    }.toList

  extension (snapshot: StrategySnapshot)
    private def in(mode: StrategyMode): Vector[Strategy] = snapshot.strategies.filter(_.mode == mode)
