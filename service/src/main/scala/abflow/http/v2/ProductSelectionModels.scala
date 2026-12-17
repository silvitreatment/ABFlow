package abflow.http.v2

import abflow.decision.product.{ProductType, TermType}
import abflow.decision.request.InterfaceType
import sttp.tapir.Schema
import sttp.tapir.json.zio.*
import zio.json.*

import zio.json.ast.Json

import InterfaceTypeV2Codecs.given
import V2JsonCodecs.given

final case class ProductSelectionRequestV2(
    amount: BigDecimal,
    interface: InterfaceType,
    partner: Option[Json] = None,
    additionalFields: Option[Map[String, String]] = None,
    productTypes: Option[List[ProductType]] = None
) derives JsonCodec, Schema

final case class ProductInfoV2(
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
) derives JsonCodec, Schema
final case class PartnerResponseV2(pointId: String, pointName: String, isBnplMultiOffer: Boolean)
    derives JsonCodec, Schema

final case class StrategyMetadataV2(strategyId: String, testGroup: Option[String] = None) derives JsonCodec, Schema

final case class ProductSelectionResponseV2(
    products: List[ProductInfoV2],
    partner: PartnerResponseV2,
    strategy: StrategyMetadataV2
) derives JsonCodec, Schema
