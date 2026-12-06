package abflow.repository.postgres

import abflow.domain.*
import zio.json.*

private[postgres] object StrategyResultRows:
  private given JsonDecoder[ProductType] = JsonDecoder.string.mapOrFail { name =>
    ProductType.values.find(_.sqlName == name).toRight("unknown product_type")
  }
  private given JsonDecoder[TermType] = JsonDecoder.string.mapOrFail { name =>
    TermType.values.find(_.toString == name).toRight("unknown term_type")
  }
  private given JsonDecoder[OfferStatus] = JsonDecoder.string.mapOrFail { name =>
    OfferStatus.values.find(_.toString == name).toRight("status must be AGR, REJ or NULL")
  }

  final case class ApplicableRow(applicable: Boolean) derives JsonDecoder
  final case class ProductRow(
      product_type: ProductType,
      tariff_id: Option[String],
      term: Option[Int],
      term_type: Option[TermType],
      min_amount: Option[BigDecimal],
      max_amount: Option[BigDecimal],
      cutoff: Option[BigDecimal],
      min_client_commission: Option[BigDecimal],
      max_client_commission: Option[BigDecimal],
      min_loan_interest_rate: Option[BigDecimal],
      max_loan_interest_rate: Option[BigDecimal]
  ) derives JsonDecoder:
    def product: SelectedProduct =
      SelectedProduct(product_type, tariff_id, term, term_type, min_amount, max_amount, cutoff,
        min_client_commission, max_client_commission, min_loan_interest_rate, max_loan_interest_rate)

  final case class OfferRow(
      offer_id: String,
      status: Option[OfferStatus],
      order_position: Option[Int],
      reject_reason: Option[String]
  ) derives JsonDecoder
