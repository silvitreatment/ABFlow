package abflow.decision.offer

final case class TariffSettings(
    baseRate: BigDecimal,
    reverseCommission: BigDecimal,
    partnerCommissionType: String
)
