package abflow.application

import abflow.domain.*
import zio.*
import zio.json.*
import zio.json.ast.Json

import java.util.UUID

final case class SelectedProduct(
    productType: ProductType,
    tariffId: Option[String] = None,
    term: Option[Int] = None,
    termType: Option[TermType] = None,
    minAmount: Option[BigDecimal] = None,
    maxAmount: Option[BigDecimal] = None,
    cutoff: Option[BigDecimal] = None,
    minClientCommission: Option[BigDecimal] = None,
    maxClientCommission: Option[BigDecimal] = None,
    minLoanInterestRate: Option[BigDecimal] = None,
    maxLoanInterestRate: Option[BigDecimal] = None
)

object SelectedProduct:
  private given JsonEncoder[ProductType] = JsonEncoder.string.contramap(_.sqlName)
  private given JsonEncoder[TermType] = JsonEncoder.string.contramap(_.toString)
  given JsonEncoder[SelectedProduct] = DeriveJsonEncoder.gen

final case class Selection(strategy: StrategyRef, products: Vector[SelectedProduct])
final case class Processing(strategy: StrategyRef, decisions: Map[String, OfferDecision])

enum DecisionError:
  case BadRequest(message: String)
  case RegistryUnavailable

final class DecisionService(
    registry: StrategyRegistry,
    executor: StrategyExecution,
    dco: Dco,
    shadowJobs: ShadowJobs,
    decisionTimeout: Duration
):
  import DecisionService.*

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
      _ <- ZIO.fail(DecisionError.BadRequest("strategyId must be nonempty")).when(strategyId.trim.isEmpty)
      _ <- ZIO.fail(DecisionError.BadRequest(s"At most $MaxOffers offers are accepted")).when(offers.size > MaxOffers)
      _ <- ZIO.fail(DecisionError.BadRequest("Offer IDs must be nonempty and unique within the request"))
        .when(offers.exists(_.id.trim.isEmpty) || offers.map(_.id).distinct.size != offers.size)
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
    yield strategies -> RequestData(requestId, context, offers, dcoResults)

  private def choose(
      candidates: List[(Strategy, StrategyScript)],
      request: RequestData
  ): UIO[Option[Selection]] =
    candidates match
      case Nil => ZIO.none
      case (strategy, predicate) :: remaining =>
        recover(strategy) {
          executor.run(request) { session =>
            evaluate(session, predicate, 1).flatMap {
              case Vector(row) => decode[ApplicableRow](predicate, row).flatMap { result =>
                if result.applicable then selectProducts(session, strategy, request.context.products).asSome
                else ZIO.none
              }
              case _ => ZIO.fail(invalidResult(predicate, "expected exactly one row"))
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
      evaluate(session, script, MaxProductRows).flatMap { rows =>
        ZIO.foreach(rows)(row => decode[ProductRow](script, row).map(_.product))
      }
    }.map { results =>
      val selected = results.flatten.filter(product => products.contains(product.productType)).distinct
      Selection(strategy.ref, selected)
    }

  private def processWith(session: StrategySession, strategy: Strategy, offers: Vector[Offer]): Task[Processing] =
    val offerIds = offers.map(_.id).toSet
    val scripts = strategy.scripts.filter(_.kind == ScriptType.OFFER_PROCESSING)
    ZIO.foldLeft(scripts)(Map.empty[String, OfferDecision]) { (decisions, script) =>
      for
        rows <- evaluate(session, script, offers.size)
        changes <- ZIO.foreach(rows) { row =>
          for
            result <- decode[OfferRow](script, row)
            _ <- ZIO.fail(invalidResult(script, "unknown offer ID")).unless(offerIds(result.offer_id))
            _ <- ZIO.fail(invalidResult(script, "reject_reason requires REJ status"))
              .when(result.reject_reason.nonEmpty && !result.status.contains(OfferStatus.REJ))
          yield OfferDecision(result.offer_id, result.status, result.order_position, result.reject_reason)
        }
        _ <- ZIO.fail(invalidResult(script, "duplicate offer IDs")).when(changes.map(_.offerId).distinct.size != changes.size)
        _ <- session.updateOffers(changes)
      yield decisions ++ changes.map(change => change.offerId -> change)
    }.map(Processing(strategy.ref, _))

  private def evaluate(session: StrategySession, script: StrategyScript, maxRows: Int): Task[Vector[Json]] =
    session.execute(script, maxRows).mapError { error =>
      val reason = error match
        case sql: java.sql.SQLException => s"SQLSTATE ${sql.getSQLState}"
        case _ => error.getClass.getSimpleName
      invalidResult(script, reason)
    }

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
      effect.disconnect.timeout(decisionTimeout).tap(result =>
        ZIO.logWarning("Strategy execution deadline exceeded").when(result.isEmpty)
      )
    }

  private def recover[A](strategy: Strategy)(effect: Task[A]): UIO[Option[A]] =
    effect.asSome.catchAll(error =>
      ZIO.logWarning(s"Strategy ${label(strategy)} evaluation failed: ${errorSummary(error)}").as(None)
    )

object DecisionService:
  val MaxOffers = 1000
  val MaxProductRows = 1000
  val Fallback: StrategyRef = StrategyRef("fallback", 0)

  private given JsonDecoder[ProductType] = JsonDecoder.string.mapOrFail { name =>
    ProductType.values.find(_.sqlName == name).toRight("unknown product_type")
  }
  private given JsonDecoder[TermType] = JsonDecoder.string.mapOrFail { name =>
    TermType.values.find(_.toString == name).toRight("unknown term_type")
  }
  private given JsonDecoder[OfferStatus] = JsonDecoder.string.mapOrFail { name =>
    OfferStatus.values.find(_.toString == name).toRight("status must be AGR, REJ or NULL")
  }

  private final case class ApplicableRow(applicable: Boolean) derives JsonDecoder
  private final case class ProductRow(
      product_type: ProductType,
      tariff_id: Option[String],
      term: Option[Int],
      term_type: Option[TermType],
      min_amount: Option[BigDecimal],
      max_amount: Option[BigDecimal],
      cutoff: Option[BigDecimal],
      min_client_commission: Option[BigDecimal],
      max_client_commission: Option[BigDecimal],
      min_loan_interest_rate: Option[BigDecimal],
      max_loan_interest_rate: Option[BigDecimal]
  ) derives JsonDecoder:
    def product: SelectedProduct =
      SelectedProduct(product_type, tariff_id, term, term_type, min_amount, max_amount, cutoff,
        min_client_commission, max_client_commission, min_loan_interest_rate, max_loan_interest_rate)

  private final case class OfferRow(
      offer_id: String,
      status: Option[OfferStatus],
      order_position: Option[Int],
      reject_reason: Option[String]
  ) derives JsonDecoder

  private final case class ShadowOffer(
      offerId: String,
      status: Option[String],
      order: Option[Int],
      rejectReason: Option[String]
  ) derives JsonEncoder

  private final case class ScriptFailure(message: String) extends RuntimeException(message)

  private def invalidResult(script: StrategyScript, message: String): ScriptFailure =
    ScriptFailure(s"${script.kind} ${script.file}: $message")

  private def errorSummary(error: Throwable): String =
    error match
      case failure: ScriptFailure => failure.message
      case _ => error.getClass.getSimpleName

  private def decode[A: JsonDecoder](script: StrategyScript, row: Json): Task[A] =
    ZIO.fromEither(row.as[A].left.map(invalidResult(script, _)))

  private def label(strategy: Strategy): String = s"${strategy.ref.id}@${strategy.ref.version}"

  private def predicates(strategies: Vector[Strategy]): List[(Strategy, StrategyScript)] =
    strategies.flatMap { strategy =>
      strategy.scripts.filter(_.kind == ScriptType.IS_APPLICABLE).map(strategy -> _)
    }.sortBy { (strategy, script) =>
      (script.createdAt.toInstant, strategy.ref.id, script.executionOrder, script.file)
    }.toList

  extension (snapshot: StrategySnapshot)
    private def in(mode: StrategyMode): Vector[Strategy] = snapshot.strategies.filter(_.mode == mode)
