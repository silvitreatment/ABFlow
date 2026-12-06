package abflow.repository.postgres

import abflow.domain.*
import cats.syntax.all.*
import doobie.*
import doobie.implicits.*
import doobie.postgres.implicits.*
import zio.json.*

private[postgres] object StrategyRequestSql:
  def insert(request: RequestData): ConnectionIO[Unit] =
    val context = request.context
    val dco = request.dcoResults.toJson
    val fields = context.additionalFields.toJson
    val partner = context.partner.map(_.toJson)
    val products = context.products.map(_.sqlName).toList
    for
      _ <- sql"""
        INSERT INTO strategy_runtime.strategy_context
          (id, amount, interface_type, channel, sub_channel, platform, sso_id, point_id,
           product_types, allow_client_commission, dco_results, additional_fields, partner)
        VALUES (${request.id}, ${context.amount}, ${context.interfaceType.map(_.kind.toString)}, ${context.channel},
                ${context.subChannel}, ${context.platform}, ${context.ssoId}, ${context.pointId},
                $products, ${context.allowClientCommission}, CAST($dco AS jsonb),
                CAST($fields AS jsonb), CAST($partner AS jsonb))
      """.update.run
      _ <- insertOffers(request, dco).whenA(request.offers.nonEmpty)
    yield ()

  private def insertOffers(request: RequestData, dco: String): ConnectionIO[Unit] =
    val context = request.context
    val batch = request.offers.map(OfferRow.from).toJson
    sql"""
      INSERT INTO strategy_runtime.strategy_offer
        (id, offer_id, product_type, offer_pid, max_term, max_term_type, application_id,
         client_commission_percent, npv, cutoff_npv, fin_institute, tariff_settings,
         first_payment_percent, partner_crm_id, interface_type, dco_results)
      SELECT ${request.id}, offer_id, product_type, offer_pid, max_term, max_term_type, application_id,
             client_commission_percent, npv, cutoff_npv, fin_institute, tariff_settings, first_payment_percent, ${context.partnerCrmId},
             ${context.interfaceType.map(_.kind.toString)}, CAST($dco AS jsonb)
      FROM jsonb_to_recordset(CAST($batch AS jsonb)) AS offer(
          offer_id TEXT, product_type TEXT, offer_pid TEXT, max_term INT, max_term_type TEXT,
          application_id TEXT, client_commission_percent NUMERIC, npv NUMERIC, cutoff_npv NUMERIC,
          fin_institute TEXT, tariff_settings JSONB, first_payment_percent INT
      )
    """.update.run.void

  private given JsonEncoder[TariffSettings] = DeriveJsonEncoder.gen[TariffSettings]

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
      tariff_settings: Option[TariffSettings],
      first_payment_percent: Option[Int]
  ) derives JsonEncoder

  private object OfferRow:
    def from(offer: Offer): OfferRow =
      OfferRow(offer.id, offer.product.sqlName, offer.pid, offer.maxTerm, offer.maxTermType.map(_.toString),
        offer.applicationId, offer.commission, offer.npv, offer.cutoffNpv, offer.finInstitute,
        offer.tariffSettings, offer.firstPaymentPercent)
