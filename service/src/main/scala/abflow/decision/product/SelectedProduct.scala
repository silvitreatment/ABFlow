package abflow.decision.product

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
