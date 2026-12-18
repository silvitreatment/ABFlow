package abflow.strategy.execution.postgres

import abflow.decision.offer.{OfferDecision, OfferStatus}
import abflow.decision.product.{ProductType, SelectedProduct, TermType}
import io.scalaland.chimney.dsl.*
import zio.json.*

private[postgres] object StrategyResultRows:
  private given JsonDecoder[ProductType] = JsonDecoder.string.mapOrFail { name =>
    ProductType.values.find(_.sqlName == name).toRight("unknown product_type")
  }
  private given JsonDecoder[TermType] = JsonDecoder.string.mapOrFail { name =>
    TermType.values.find(_.toString == name).toRight("unknown term_type")
  }
  private given JsonCodec[OfferStatus] = JsonCodec.string.transformOrFail(
    name => OfferStatus.values.find(_.toString == name).toRight("status must be AGR, REJ or NULL"),
    _.toString
  )

  final case class ApplicableRow(applicable: Boolean) derives JsonDecoder

  @jsonMemberNames(SnakeCase)
  final case class ProductRow(
      productType: ProductType,
      tariffId: Option[String],
      term: Option[Int],
      termType: Option[TermType],
      minAmount: Option[BigDecimal],
      maxAmount: Option[BigDecimal],
      cutoff: Option[BigDecimal],
      minClientCommission: Option[BigDecimal],
      maxClientCommission: Option[BigDecimal],
      minLoanInterestRate: Option[BigDecimal],
      maxLoanInterestRate: Option[BigDecimal]
  ) derives JsonDecoder:
    def product: SelectedProduct = this.transformInto[SelectedProduct]

  @jsonMemberNames(SnakeCase)
  final case class OfferRow(
      offerId: String,
      status: Option[OfferStatus],
      orderPosition: Option[Int],
      rejectReason: Option[String]
  ) derives JsonCodec:
    def decision: OfferDecision =
      this.into[OfferDecision].withFieldRenamed(_.orderPosition, _.order).transform

  object OfferRow:
    def from(decision: OfferDecision): OfferRow =
      decision.into[OfferRow].withFieldRenamed(_.order, _.orderPosition).transform
