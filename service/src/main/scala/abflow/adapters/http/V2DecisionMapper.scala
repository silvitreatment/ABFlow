package abflow.adapters.http

import abflow.domain.*
import zio.json.ast.Json

private[http] object V2DecisionMapper:
  def selectionContext(request: ProductSelectionRequestV2): RequestContext =
    val products = request.productTypes.fold(ProductType.values.toVector)(_.toVector.distinct)
    buildContext(Some(request.amount), Some(request.interface), None, request.partner, request.additionalFields, products)

  def processingInput(request: OfferProcessingRequestV2): (RequestContext, Vector[Offer]) =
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
    context -> offers

  def selectionResponse(
      selection: Selection,
      partner: Option[Json],
      pointId: Option[String]
  ): ProductSelectionResponseV2 =
    ProductSelectionResponseV2(
      selection.products.map(p => ProductInfoV2(p.productType, p.tariffId, p.term, p.termType,
        p.minAmount, p.maxAmount, p.cutoff, p.minClientCommission, p.maxClientCommission,
        p.minLoanInterestRate, p.maxLoanInterestRate)).toList,
      partnerResponse(partner, pointId),
      StrategyMetadataV2(selection.strategy.id)
    )

  def processingResponse(request: OfferProcessingRequestV2, result: Processing): OfferProcessingResponseV2 =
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

  private def toOffer(product: ProductType, input: OfferInput): Offer =
    Offer(input.offerId, product, input.offerPid, input.maxTerm, input.maxTermType, input.applicationId,
      input.clientCommissionPercent, input.npv, input.cutoffNpv, input.finInstitute,
      input.tariffSettings,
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
      amount, interface,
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
      channel: Option[String],
      subChannel: Option[String],
      platform: Option[String],
      ssoId: Option[String]
  )

  private def toRouting(interface: InterfaceType): Routing =
    def normalize[A](value: Option[A]): Option[String] =
      value.map(_.toString.toUpperCase(java.util.Locale.ROOT)).filterNot(_ == "EMPTY")

    interface match
      case Dolyame(channel, subChannel) =>
        Routing(normalize(channel), normalize(subChannel), None, None)
      case DB(channel, subChannel, platform, ssoId) =>
        Routing(normalize(channel), normalize(subChannel), normalize(platform), Some(ssoId))
      case Shopping(channel, subChannel, platform, ssoId) =>
        Routing(normalize(channel), normalize(subChannel), normalize(platform), Some(ssoId))
      case TInstallment(channel, subChannel, platform, ssoId) =>
        Routing(normalize(channel), normalize(subChannel), normalize(platform), Some(ssoId))
