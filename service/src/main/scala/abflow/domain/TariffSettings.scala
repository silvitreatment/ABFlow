package abflow.domain

final case class TariffSettings(
    baseRate: BigDecimal,
    reverseCommission: BigDecimal,
    partnerCommissionType: String
)
