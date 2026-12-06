package abflow.adapters.postgres

import abflow.application.{StrategyExecution, StrategySession}
import abflow.domain.*
import cats.syntax.all.*
import doobie.*
import doobie.implicits.*
import doobie.postgres.implicits.*
import zio.{Semaphore, Task, ZIO}
import zio.interop.catz.*
import zio.json.*
import zio.json.ast.Json

import java.sql.DriverManager
import java.util.{Properties, UUID}
import scala.util.Try

final class PostgresStrategyExecution(
    jdbcUrl: String,
    credentials: Postgres.Credentials,
    permits: Semaphore,
    statementTimeoutMs: Int
) extends StrategyExecution:
  import PostgresStrategyExecution.*

  def run[A](request: RequestData)(evaluate: StrategySession => Task[A]): Task[A] =
    permits.withPermit {
      val connect = ZIO.attemptBlocking {
        val properties = new Properties()
        properties.setProperty("user", credentials.user)
        properties.setProperty("password", credentials.password)
        properties.setProperty("connectTimeout", "3")
        properties.setProperty("socketTimeout", "15")
        DriverManager.getConnection(jdbcUrl, properties)
      }
      ZIO.acquireReleaseWith(connect)(connection => ZIO.attemptBlocking(connection.close()).ignore) { connection =>
        val xa = Transactor.fromConnection[Task](connection, None)
          .copy(strategy0 = doobie.util.transactor.Strategy.void)
        for
          _ <- doobie.free.connection.setAutoCommit(false).transact(xa)
          _ <- initialize(request).transact(xa)
          result <- evaluate(new PostgresSession(xa))
        yield result
      }
    }

  private def initialize(request: RequestData): ConnectionIO[Unit] =
    val context = request.context
    val timeout = s"${statementTimeoutMs}ms"
    val dco = request.dcoResults.toJson
    val fields = context.additionalFields.toJson
    val partner = context.partner.map(_.toJson)
    val products = context.products.map(_.sqlName).toList
    val pointUuid = context.pointId.flatMap(value => Try(UUID.fromString(value)).toOption)
    for
      _ <- sql"SELECT set_config('statement_timeout', $timeout, true)".query[String].unique
      _ <- sql"SELECT strategy_runtime.prepare_request(${request.id}) IS NULL".query[Boolean].unique
      _ <- sql"""
        INSERT INTO pg_temp.strategy_context
          (id, amount, interface_type, channel, sub_channel, platform, sso_id, point_id,
           product_types, allow_client_commission, dco_results, additional_fields, partner)
        VALUES (${request.id}, ${context.amount}, ${context.interfaceType}, ${context.channel},
                ${context.subChannel}, ${context.platform}, ${context.ssoId}, ${context.pointId},
                $products, ${context.allowClientCommission}, CAST($dco AS jsonb),
                CAST($fields AS jsonb), CAST($partner AS jsonb))
      """.update.run
      _ <- insertOffers(request, pointUuid, dco).whenA(request.offers.nonEmpty)
    yield ()

  private def insertOffers(request: RequestData, pointUuid: Option[UUID], dco: String): ConnectionIO[Unit] =
    val context = request.context
    val batch = request.offers.map(OfferRow.from).toJson
    sql"""
      INSERT INTO pg_temp.strategy_offer
        (id, offer_id, product_type, offer_pid, max_term, max_term_type, application_id,
         client_commission_percent, npv, cutoff_npv, fin_institute, tariff_settings,
         first_payment_percent, partner_crm_id, interface_type, dco_results)
      SELECT ${request.id}, offer_id, product_type, offer_pid, max_term, max_term_type, application_id,
             client_commission_percent, npv, partner_settings.resolve_cutoff(
                 product_type, ${context.interfaceType}, ${context.channel}, $pointUuid, cutoff_npv
             ), fin_institute, tariff_settings, first_payment_percent, ${context.partnerCrmId},
             ${context.interfaceType}, CAST($dco AS jsonb)
      FROM jsonb_to_recordset(CAST($batch AS jsonb)) AS offer(
          offer_id TEXT, product_type TEXT, offer_pid TEXT, max_term INT, max_term_type TEXT,
          application_id TEXT, client_commission_percent NUMERIC, npv NUMERIC, cutoff_npv NUMERIC,
          fin_institute TEXT, tariff_settings JSONB, first_payment_percent INT
      )
    """.update.run.void

  private class PostgresSession(xa: Transactor[Task]) extends StrategySession:
    def execute(script: StrategyScript, maxRows: Int): Task[Vector[Json]] =
      sql"SELECT result::text FROM strategy_runtime.run_script(${script.sql}, $maxRows) AS result"
        .query[String].to[Vector].transact(xa).flatMap { rows =>
          ZIO.fromEither(rows.traverse(_.fromJson[Json]).leftMap(new IllegalStateException(_)))
        }

    def updateOffers(decisions: Vector[OfferDecision]): Task[Unit] =
      val batch = decisions.map(DecisionRow.from).toJson
      sql"""
        UPDATE pg_temp.strategy_offer AS offer
        SET status = patch.status, order_position = patch.order_position, reject_reason = patch.reject_reason
        FROM jsonb_to_recordset(CAST($batch AS jsonb)) AS patch(
          offer_id TEXT, status TEXT, order_position INT, reject_reason TEXT
        )
        WHERE offer.offer_id = patch.offer_id
      """.update.run.void.transact(xa).when(decisions.nonEmpty).unit

object PostgresStrategyExecution:
  private final case class OfferRow(
      offer_id: String,
      product_type: String,
      offer_pid: Option[String],
      max_term: Option[Int],
      max_term_type: Option[String],
      application_id: Option[String],
      client_commission_percent: Option[BigDecimal],
      npv: Option[BigDecimal],
      cutoff_npv: Option[BigDecimal],
      fin_institute: Option[String],
      tariff_settings: Option[Json],
      first_payment_percent: Option[Int]
  ) derives JsonEncoder

  private object OfferRow:
    def from(offer: Offer): OfferRow =
      OfferRow(offer.id, offer.product.sqlName, offer.pid, offer.maxTerm, offer.maxTermType,
        offer.applicationId, offer.commission, offer.npv, offer.cutoffNpv, offer.finInstitute,
        offer.tariffSettings, offer.firstPaymentPercent)

  private final case class DecisionRow(
      offer_id: String,
      status: Option[String],
      order_position: Option[Int],
      reject_reason: Option[String]
  ) derives JsonEncoder

  private object DecisionRow:
    def from(decision: OfferDecision): DecisionRow =
      DecisionRow(decision.offerId, decision.status.map(_.toString), decision.order, decision.rejectReason)
