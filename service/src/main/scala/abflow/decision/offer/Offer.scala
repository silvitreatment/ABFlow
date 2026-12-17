package abflow.decision.offer

import abflow.decision.product.{ProductType, TermType}
final case class Offer(
    id: String,
    product: ProductType,
    pid: Option[String],
    maxTerm: Option[Int],
    maxTermType: Option[TermType],
    applicationId: Option[String],
    commission: Option[BigDecimal],
    npv: Option[BigDecimal],
    cutoffNpv: Option[BigDecimal],
    finInstitute: Option[String],
    tariffSettings: Option[TariffSettings],
    firstPaymentPercent: Option[Int]
)
