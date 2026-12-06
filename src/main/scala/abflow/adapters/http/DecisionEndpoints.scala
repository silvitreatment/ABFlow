package abflow.adapters.http

import abflow.adapters.http.V2Models.*
import abflow.application.{DecisionError, DecisionService, StrategyRegistry}
import abflow.domain.*
import sttp.model.StatusCode
import sttp.tapir.json.zio.*
import sttp.tapir.server.ziohttp.ZioHttpInterpreter
import sttp.tapir.ztapir.*
import zio.*
import zio.json.*
import zio.json.ast.Json

import java.util.UUID
import scala.util.Try

final class DecisionEndpoints(service: DecisionService, registry: StrategyRegistry):
  private val base = endpoint.errorOut(statusCode.and(jsonBody[ApiError]))
  private val requestIdHeader = header[Option[String]]("X-Request-Id")

  private val select = base.post
    .in("v2" / "product_selection")
    .in(requestIdHeader)
    .in(jsonBody[ProductSelectionRequestV2])
    .out(jsonBody[ProductSelectionResponseV2])
    .zServerLogic[Any] { (headerValue, request) =>
      val products = request.productTypes.fold(ProductType.values.toVector)(_.toVector.distinct)
      val context = buildContext(Some(request.amount), Some(request.interface), None, request.partner,
        request.additionalFields, products)
      (for
        id <- requestId(headerValue)
        selection <- service.select(context, id)
        response = ProductSelectionResponseV2(
          selection.products.map(p => ProductInfoV2(p.productType, p.tariffId, p.term, p.termType,
            p.minAmount, p.maxAmount, p.cutoff, p.minClientCommission, p.maxClientCommission,
            p.minLoanInterestRate, p.maxLoanInterestRate)).toList,
          partnerResponse(request.partner, context.pointId),
          StrategyMetadataV2(selection.strategy.id)
        )
      yield response).mapError(httpError)
    }

  private val process = base.post
    .in("v2" / "offer_processing")
    .in(requestIdHeader)
    .in(jsonBody[OfferProcessingRequestV2])
    .out(jsonBody[OfferProcessingResponseV2])
    .zServerLogic[Any] { (headerValue, request) =>
      val groups = Vector(
        ProductType.BNPL -> request.bnplOffers,
        ProductType.POS -> request.posOffers,
        ProductType.RPK -> request.rpkOffers,
        ProductType.BNPL_BROKER -> request.brokerOffers,
        ProductType.POS_BROKER -> request.posBrokerOffers,
        ProductType.CREDIT_CARD -> request.creditCardOffers
      )
      val offers = groups.flatMap((product, inputs) => inputs.toVector.flatten.map(toOffer(product, _)))
      val context = buildContext(request.amount, request.interface, Some(request.ssoId), request.partner,
        request.additionalFields, groups.collect { case (product, Some(_)) => product })
      (for
        id <- requestId(headerValue)
        result <- service.process(request.strategyId, context, id, offers)
      yield
        def output(inputs: Option[List[OfferInput]]): Option[List[OfferOutput]] =
          inputs.map(_.map { input =>
            val decision = result.decisions.get(input.offerId)
            OfferOutput(input.offerId, input.maxTerm, input.maxTermType, decision.flatMap(_.status),
              decision.flatMap(_.order), decision.flatMap(_.rejectReason), input.applicationId,
              input.clientCommissionPercent, input.npv)
          })

        OfferProcessingResponseV2(output(request.bnplOffers), output(request.posOffers), output(request.rpkOffers),
          output(request.brokerOffers), output(request.posBrokerOffers), output(request.creditCardOffers),
          OfferStrategyMetadata(result.strategy.id))
      ).mapError(httpError)
    }

  private val readiness = base.get.in("health" / "ready").out(stringBody).zServerLogic[Any] { _ =>
    registry.current.as("ready").mapError(_ => httpError(DecisionError.RegistryUnavailable))
  }

  val routes = ZioHttpInterpreter().toHttp[Any](List(select, process, readiness))

  private def requestId(value: Option[String]): IO[DecisionError, UUID] =
    value match
      case None => Random.nextUUID
      case Some(raw) => ZIO.fromTry(Try(UUID.fromString(raw)).filter(_.toString.equalsIgnoreCase(raw)))
        .orElseFail(DecisionError.BadRequest("X-Request-Id must be a UUID"))

  private def httpError(error: DecisionError): (StatusCode, ApiError) =
    error match
      case DecisionError.BadRequest(message) =>
        StatusCode.BadRequest -> ApiError("BAD_REQUEST", message)
      case DecisionError.RegistryUnavailable =>
        StatusCode.ServiceUnavailable -> ApiError("REGISTRY_UNAVAILABLE", "Strategy registry is temporarily unavailable")

  private def toOffer(product: ProductType, input: OfferInput): Offer =
    Offer(input.offerId, product, input.offerPid, input.maxTerm, input.maxTermType.map(_.toString), input.applicationId,
      input.clientCommissionPercent, input.npv, input.cutoffNpv, input.finInstitute,
      input.tariffSettings.flatMap(_.toJsonAST.toOption),
      input.firstPaymentPercent)

  private def buildContext(
      amount: Option[BigDecimal],
      interface: Option[InterfaceType],
      ssoId: Option[String],
      partner: Option[Json],
      additional: Option[Map[String, String]],
      products: Vector[ProductType]
  ): RequestContext =
    val fields = additional.getOrElse(Map.empty)
    val partnerFields = objectFields(partner)
    val routing = interface.map(toRouting)
    RequestContext(
      amount, routing.map(_.name),
      routing.flatMap(_.channel).orElse(textField(partnerFields, "channel")).orElse(fields.get("channel")),
      routing.flatMap(_.subChannel).orElse(fields.get("sub_channel")),
      routing.flatMap(_.platform).orElse(fields.get("platform")),
      ssoId.orElse(routing.flatMap(_.ssoId)).orElse(fields.get("sso_id")),
      textField(partnerFields, "pointId").orElse(fields.get("point_id")),
      products, fields.get("allow_client_commission").flatMap(_.toBooleanOption), fields, partner,
      textField(partnerFields, "crmId").orElse(fields.get("partner_crm_id"))
    )

  private def objectFields(value: Option[Json]): Map[String, Json] =
    value.collect { case obj: Json.Obj => obj.fields.toMap }.getOrElse(Map.empty)

  private def textField(fields: Map[String, Json], key: String): Option[String] =
    fields.get(key).collect { case Json.Str(value) => value }

  private def partnerResponse(input: Option[Json], pointId: Option[String]): PartnerResponseV2 =
    val fields = objectFields(input)
    PartnerResponseV2(
      pointId.getOrElse(""),
      textField(fields, "pointName").getOrElse(""),
      fields.get("isBnplMultiOffer").contains(Json.Bool(true))
    )

  private case class Routing(
      name: String,
      channel: Option[String],
      subChannel: Option[String],
      platform: Option[String],
      ssoId: Option[String]
  )

  private def toRouting(interface: InterfaceType): Routing =
    def normalize[A](value: Option[A]): Option[String] =
      value.map(_.toString.toUpperCase(java.util.Locale.ROOT)).filterNot(_ == "EMPTY")

    interface match
      case InterfaceType.Dolyame(channel, subChannel) =>
        Routing("DOLYAME", normalize(channel), normalize(subChannel), None, None)
      case InterfaceType.DB(channel, subChannel, platform, ssoId) =>
        Routing("DB", normalize(channel), normalize(subChannel), normalize(platform), Some(ssoId))
      case InterfaceType.Shopping(channel, subChannel, platform, ssoId) =>
        Routing("SHOPPING", normalize(channel), normalize(subChannel), normalize(platform), Some(ssoId))
      case InterfaceType.TInstallment(channel, subChannel, platform, ssoId) =>
        Routing("T_INSTALLMENT", normalize(channel), normalize(subChannel), normalize(platform), Some(ssoId))
