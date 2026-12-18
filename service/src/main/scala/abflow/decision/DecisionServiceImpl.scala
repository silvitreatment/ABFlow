package abflow.decision

import abflow.cutoff.CutoffService
import abflow.dco.Dco
import abflow.decision.offer.Offer
import abflow.decision.processing.{OfferProcessing, Processing}
import abflow.decision.product.SelectedProduct
import abflow.decision.request.RequestContext
import abflow.decision.selection.{ProductSelection, Selection}
import abflow.decision.shadow.{ShadowJobs, ShadowResultJson}
import abflow.strategy.{ScriptType, Strategy, StrategyMode, StrategyScript}
import abflow.strategy.execution.{StrategyRequest, StrategyExecutionRepository, StrategyScriptError}
import abflow.strategy.registry.{StrategyRegistry, StrategySnapshot}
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
    def evaluate(request: StrategyRequest, strategy: Strategy): Task[Processing] =
      executor.run(request)(OfferProcessing.evaluate(_, strategy, offers))

    for
      _ <- ZIO.fail(DecisionError.MissingStrategyId).when(strategyId.trim.isEmpty)
      _ <- ZIO.fail(DecisionError.TooManyOffers(config.maxOffers)).when(offers.size > config.maxOffers)
      _ <- ZIO.fail(DecisionError.EmptyOfferId).when(offers.exists(_.id.trim.isEmpty))
      _ <- ZIO.fail(DecisionError.DuplicateOfferId).when(offers.map(_.id).distinct.size != offers.size)
      prepared <- prepare(context, requestId, offers)
      (strategies, request) = prepared
      selected = strategies.in(StrategyMode.Enabled).find(_.ref.id == strategyId)
      result <- selected match
        case Some(strategy) => withinDeadline(requestId)(recover(strategy)(evaluate(request, strategy).asSome)).map(_.flatten)
        case None => ZIO.none
      _ <- shadow(strategies.in(StrategyMode.Shadow), request) { strategy =>
        evaluate(request, strategy).map { processing =>
          processing.decisions.values.toVector.sortBy(_.offerId).map { change =>
            ShadowOffer(change.offerId, change.status.map(_.toString), change.order, change.rejectReason)
          }.toJson
        }
      }
    yield result.getOrElse(Processing(Fallback, Map.empty))

  private def prepare(
      context: RequestContext,
      requestId: UUID,
      offers: Vector[Offer]
  ): UIO[(StrategySnapshot, StrategyRequest)] =
    for
      strategies <- registry.current.orElseSucceed(StrategySnapshot(Vector.empty))
      keys = strategies.strategies.flatMap(_.dcoKeys).toSet
      dcoResults <- dco.resolve(context, keys).catchAll(error =>
        ZIO.logWarning(s"DCO request failed: ${errorSummary(error)}").as(Json.Obj())
      )
      resolved <- if strategies.strategies.isEmpty then ZIO.succeed(offers) else cutoff.resolve(context, offers)
    yield strategies -> StrategyRequest(requestId, context, resolved, dcoResults)

  private def choose(
      candidates: List[(Strategy, StrategyScript)],
      request: StrategyRequest
  ): UIO[Option[Selection]] =
    candidates match
      case Nil => ZIO.none
      case (strategy, predicate) :: remaining =>
        recover(strategy) {
          executor.run(request) { session =>
            session.isApplicable(predicate).flatMap { applicable =>
              if applicable then
                ProductSelection.evaluate(session, strategy, request.context.products, config.maxProductRows).asSome
              else ZIO.none
            }
          }
        }.flatMap { result =>
          result match
            case selection @ Some(_) => ZIO.succeed(selection)
            case None => choose(remaining, request)
        }

  private def shadow(
      strategies: Vector[Strategy],
      request: StrategyRequest
  )(evaluate: Strategy => Task[String]): UIO[Unit] =
    ZIO.foreachDiscard(strategies) { strategy =>
      shadowJobs.submit {
        withinDeadline(request.id)(evaluate(strategy)
          .flatMap(result => ZIO.logInfo(s"Shadow strategy ${label(strategy)} result: $result"))
          .catchAll(error => ZIO.logWarning(s"Shadow strategy ${label(strategy)} failed: ${errorSummary(error)}"))).unit
      }
    }

  private def withinDeadline[A](requestId: UUID)(effect: UIO[A]): UIO[Option[A]] =
    ZIO.logAnnotate("requestId", requestId.toString) {
      effect.disconnect.timeout(config.timeout).tap(result =>
        ZIO.logWarning("Strategy execution deadline exceeded").when(result.isEmpty)
      )
    }

  private def recover[A](strategy: Strategy)(effect: Task[Option[A]]): UIO[Option[A]] =
    effect.catchAll(error =>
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
