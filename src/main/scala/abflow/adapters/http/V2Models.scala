package abflow.adapters.http

import abflow.domain.{OfferStatus, ProductType, TermType}
import sttp.tapir.Schema
import sttp.tapir.json.zio.*
import zio.json.*
import zio.json.ast.Json

object V2Models:
  given JsonCodec[ProductType] = JsonCodec.string.transformOrFail(
    name => ProductType.values.find(_.sqlName == name).toRight(s"Unknown product type: $name"),
    _.sqlName
  )
  given Schema[ProductType] = Schema.string
  given JsonCodec[OfferStatus] = JsonCodec.string.transformOrFail(
    name => OfferStatus.values.find(_.toString == name).toRight(s"Unknown offer status: $name"),
    _.toString
  )
  given Schema[OfferStatus] = Schema.derivedEnumeration.defaultStringBased
  given JsonCodec[TermType] = JsonCodec.string.transformOrFail(
    name => TermType.values.find(_.toString == name).toRight("Unknown term type"),
    _.toString
  )
  given Schema[TermType] = Schema.derivedEnumeration.defaultStringBased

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

  final case class OfferProcessingRequestV2(
      strategyId: String,
      bnplOffers: Option[List[OfferInput]] = None,
      posOffers: Option[List[OfferInput]] = None,
      rpkOffers: Option[List[OfferInput]] = None,
      brokerOffers: Option[List[OfferInput]] = None,
      posBrokerOffers: Option[List[OfferInput]] = None,
      creditCardOffers: Option[List[OfferInput]] = None,
      ssoId: String,
      interface: Option[InterfaceType] = None,
      additionalFields: Option[Map[String, String]] = None,
      partner: Option[Json] = None,
      amount: Option[BigDecimal] = None
  ) derives JsonCodec, Schema

  final case class TariffSettings(
      baseRate: BigDecimal,
      reverseCommission: BigDecimal,
      partnerCommissionType: String
  ) derives JsonCodec, Schema

  final case class OfferInput(
      offerId: String,
      offerPid: Option[String] = None,
      maxTerm: Option[Int] = None,
      maxTermType: Option[TermType] = None,
      applicationId: Option[String] = None,
      clientCommissionPercent: Option[BigDecimal] = None,
      npv: Option[BigDecimal] = None,
      cutoffNpv: Option[BigDecimal] = None,
      finInstitute: Option[String] = None,
      tariffSettings: Option[TariffSettings] = None,
      firstPaymentPercent: Option[Int] = None
  ) derives JsonCodec, Schema

  final case class OfferOutput(
      offerId: String,
      maxTerm: Option[Int] = None,
      maxTermType: Option[TermType] = None,
      status: Option[OfferStatus] = None,
      order: Option[Int] = None,
      rejectReason: Option[String] = None,
      applicationId: Option[String] = None,
      clientCommissionPercent: Option[BigDecimal] = None,
      npv: Option[BigDecimal] = None
  ) derives JsonCodec, Schema

  final case class OfferStrategyMetadata(strategyId: String) derives JsonCodec, Schema

  final case class ShoppingPosOffersMeta(
      replacementMap: Map[String, OfferOutput],
      emptyReason: Option[String] = None
  ) derives JsonCodec, Schema

  final case class OfferProcessingResponseV2(
      bnplOffers: Option[List[OfferOutput]] = None,
      posOffers: Option[List[OfferOutput]] = None,
      rpkOffers: Option[List[OfferOutput]] = None,
      brokerOffers: Option[List[OfferOutput]] = None,
      posBrokerOffers: Option[List[OfferOutput]] = None,
      creditCardOffers: Option[List[OfferOutput]] = None,
      strategy: OfferStrategyMetadata,
      shoppingPosOffersMeta: Option[ShoppingPosOffersMeta] = None
  ) derives JsonCodec, Schema

  final case class ApiError(code: String, message: String) derives JsonCodec, Schema
