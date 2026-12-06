package abflow.domain

import java.util.UUID
import zio.json.ast.Json

enum ProductType:
  case BNPL, POS, RPK, BNPL_BROKER, POS_BROKER, CREDIT_CARD

  def sqlName: String = toString

enum TermType:
  case DAY, WEEK, MONTH, YEAR

enum OfferStatus:
  case AGR, REJ

final case class Offer(
    id: String,
    product: ProductType,
    pid: Option[String],
    maxTerm: Option[Int],
    maxTermType: Option[String],
    applicationId: Option[String],
    commission: Option[BigDecimal],
    npv: Option[BigDecimal],
    cutoffNpv: Option[BigDecimal],
    finInstitute: Option[String],
    tariffSettings: Option[Json],
    firstPaymentPercent: Option[Int]
)

final case class OfferDecision(
    offerId: String,
    status: Option[OfferStatus],
    order: Option[Int],
    rejectReason: Option[String]
)

final case class RequestContext(
    amount: Option[BigDecimal],
    interfaceType: Option[String],
    channel: Option[String],
    subChannel: Option[String],
    platform: Option[String],
    ssoId: Option[String],
    pointId: Option[String],
    products: Vector[ProductType],
    allowClientCommission: Option[Boolean],
    additionalFields: Map[String, String],
    partner: Option[Json],
    partnerCrmId: Option[String]
)

final case class RequestData(
    id: UUID,
    context: RequestContext,
    offers: Vector[Offer],
    dcoResults: Json
)
