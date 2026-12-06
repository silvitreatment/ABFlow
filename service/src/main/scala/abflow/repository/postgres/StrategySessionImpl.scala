package abflow.repository.postgres

import abflow.domain.{OfferDecision, SelectedProduct, StrategyScript}
import abflow.repository.{StrategyScriptError, StrategySession}
import doobie.*
import doobie.implicits.*
import zio.*
import zio.interop.catz.*
import zio.json.*

private[postgres] final class StrategySessionImpl(xa: Transactor[Task]) extends StrategySession:
  import StrategySessionImpl.*

  import StrategyResultRows.*

  def isApplicable(script: StrategyScript): Task[Boolean] =
    query[ApplicableRow](script, maxRows = 1).flatMap {
      case Vector(row) => ZIO.succeed(row.applicable)
      case _ => ZIO.fail(StrategyScriptError(script, "expected exactly one row"))
    }

  def selectProducts(script: StrategyScript, maxRows: Int): Task[Vector[SelectedProduct]] =
    query[ProductRow](script, maxRows).map(_.map(_.product))

  def processOffers(script: StrategyScript, maxRows: Int): Task[Vector[OfferDecision]] =
    query[OfferRow](script, maxRows).map(_.map { row =>
      OfferDecision(row.offer_id, row.status, row.order_position, row.reject_reason)
    })

  private def query[A: JsonDecoder](script: StrategyScript, maxRows: Int): Task[Vector[A]] =
    sql"SELECT result::text FROM strategy_runtime.run_script(${script.sql}, $maxRows) AS result"
      .query[String].to[Vector].transact(xa).mapError { error =>
        val detail = error match
          case sql: java.sql.SQLException => s"SQLSTATE ${sql.getSQLState}"
          case _ => error.getClass.getSimpleName
        StrategyScriptError(script, detail)
      }.flatMap { rows =>
        ZIO.foreach(rows)(row => ZIO.fromEither(row.fromJson[A].left.map(StrategyScriptError(script, _))))
      }

  def updateOffers(decisions: Vector[OfferDecision]): Task[Unit] =
    val batch = decisions.map(DecisionRow.from).toJson
    sql"""
      UPDATE strategy_runtime.strategy_offer AS offer
      SET status = patch.status, order_position = patch.order_position, reject_reason = patch.reject_reason
      FROM jsonb_to_recordset(CAST($batch AS jsonb)) AS patch(
        offer_id TEXT, status TEXT, order_position INT, reject_reason TEXT
      )
      WHERE offer.offer_id = patch.offer_id
    """.update.run.transact(xa).when(decisions.nonEmpty).unit

private object StrategySessionImpl:
  private final case class DecisionRow(
      offer_id: String,
      status: Option[String],
      order_position: Option[Int],
      reject_reason: Option[String]
  ) derives JsonEncoder

  private object DecisionRow:
    def from(decision: OfferDecision): DecisionRow =
      DecisionRow(decision.offerId, decision.status.map(_.toString), decision.order, decision.rejectReason)
