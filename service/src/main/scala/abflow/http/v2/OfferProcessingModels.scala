package abflow.http.v2

import abflow.decision.offer.{OfferStatus, TariffSettings}
import abflow.decision.product.TermType
import abflow.decision.request.InterfaceType
import sttp.tapir.Schema
import sttp.tapir.json.zio.*
import zio.json.*

import zio.json.ast.Json

import InterfaceTypeV2Codecs.given
import V2JsonCodecs.given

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
