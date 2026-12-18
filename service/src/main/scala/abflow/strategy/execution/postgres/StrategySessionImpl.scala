package abflow.strategy.execution.postgres

import abflow.decision.offer.OfferDecision
import abflow.decision.product.SelectedProduct
import abflow.strategy.StrategyScript
import abflow.strategy.execution.{StrategyScriptError, StrategySession}
import doobie.*
import doobie.implicits.*
import doobie.postgres.implicits.*
import io.scalaland.chimney.dsl.*
import zio.*
import zio.interop.catz.*
import zio.json.*

import java.util.UUID
import org.postgresql.core.Parser
import scala.jdk.CollectionConverters.*

private[postgres] final class StrategySessionImpl(xa: Transactor[Task], requestId: UUID) extends StrategySession:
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
    query[OfferRow](script, maxRows).map(_.map(_.decision))

  private def query[A: JsonDecoder](script: StrategyScript, maxRows: Int): Task[Vector[A]] =
    val readRows = for
      _ <- sql"SET LOCAL search_path = pg_catalog, strategy_runtime, pg_temp".update.run
      _ <- sql"SET LOCAL standard_conforming_strings = on".update.run
      _ <- declareCursor(script.sql)
      rows <- Fragment.const(s"FETCH FORWARD ${maxRows.toLong + 1} FROM strategy_result").query[String].to[Vector]
      _ <- sql"CLOSE strategy_result".update.run
    yield rows

    readRows.transact(xa).mapError { error =>
      val detail = error match
        case sql: java.sql.SQLException => s"SQLSTATE ${sql.getSQLState}"
        case invalid: IllegalArgumentException => invalid.getMessage
        case _ => error.getClass.getSimpleName
      StrategyScriptError(script, detail)
    }.flatMap { rows =>
      if rows.size > maxRows then ZIO.fail(StrategyScriptError(script, s"returned more than $maxRows rows"))
      else ZIO.foreach(rows)(row => ZIO.fromEither(row.fromJson[A].left.map(StrategyScriptError(script, _))))
    }

  private def declareCursor(source: String): ConnectionIO[Unit] = FC.raw { connection =>
    // PostgreSQL's JDBC parser handles semicolons inside literals and comments.
    val statements = Parser.parseJdbcSql(source, true, false, true, false, false).asScala
      .map(_.nativeSql)
    require(statements.count(sql => !isOnlyComment(sql)) == 1, "expected one SQL statement")
    val query = statements.mkString("\n")
    val declaration =
      s"DECLARE strategy_result NO SCROLL CURSOR FOR SELECT to_jsonb(result)::text FROM (\n$query\n) AS result"
    require(Parser.parseJdbcSql(declaration, true, false, true, false, false).size() == 1,
      "expected one SQL statement")

    // Use a plain statement so PostgreSQL operators such as JSONB's ? need no JDBC escaping.
    scala.util.Using.resource(connection.createStatement()) { statement =>
      statement.setEscapeProcessing(false)
      statement.execute(declaration)
      ()
    }
  }

  def updateOffers(decisions: Vector[OfferDecision]): Task[Unit] =
    val batch = decisions.map(DecisionRow.from).toJson
    sql"""
      UPDATE strategy_runtime.strategy_offer AS offer
      SET status = patch.status, order_position = patch.order_position, reject_reason = patch.reject_reason
      FROM jsonb_to_recordset(CAST($batch AS jsonb)) AS patch(
        offer_id TEXT, status TEXT, order_position INT, reject_reason TEXT
      )
      WHERE offer.id = $requestId AND offer.offer_id = patch.offer_id
    """.update.run.transact(xa).when(decisions.nonEmpty).unit

private object StrategySessionImpl:
  private def isOnlyComment(sql: String): Boolean =
    val chars = sql.toCharArray
    var index = 0
    while index < chars.length do
      if chars(index).isWhitespace then index += 1
      else if sql.startsWith("--", index) then index = Parser.parseLineComment(chars, index) + 1
      else if sql.startsWith("/*", index) then index = Parser.parseBlockComment(chars, index) + 1
      else return false
    true

  @jsonMemberNames(SnakeCase)
  private final case class DecisionRow(
      offerId: String,
      status: Option[String],
      orderPosition: Option[Int],
      rejectReason: Option[String]
  ) derives JsonEncoder

  private object DecisionRow:
    def from(decision: OfferDecision): DecisionRow =
      decision.into[DecisionRow]
        .withFieldRenamed(_.order, _.orderPosition)
        .withFieldComputed(_.status, _.status.map(_.toString))
        .transform
