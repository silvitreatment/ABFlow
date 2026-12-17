package abflow.http.v2

import abflow.decision.offer.TariffSettings
import abflow.decision.product.TermType
import abflow.decision.request.{DB, DBChannel, DBPlatform, DBSubChannel, Dolyame, DolyameChannel, DolyameSubChannel, InterfaceType, Shopping, ShoppingChannel, TInstallment, TInstallmentChannel}
import zio.json.*
import zio.json.ast.Json
import zio.test.*

object InterfaceTypeV2Spec extends ZIOSpecDefault:
  import InterfaceTypeV2Codecs.given

  private val variants: List[(String, InterfaceType)] = List(
    """{"name":"Dolyame","channel":"Online","subChannel":"Empty"}""" ->
      Dolyame(Some(DolyameChannel.Online), Some(DolyameSubChannel.Empty)),
    """{"name":"DB","channel":"Empty","subChannel":"Empty","platform":"Empty","ssoId":"interface"}""" ->
      DB(Some(DBChannel.Empty), Some(DBSubChannel.Empty), Some(DBPlatform.Empty), "interface"),
    """{"name":"Shopping","channel":"SHOPPING_POS","ssoId":"shopper"}""" ->
      Shopping(Some(ShoppingChannel.SHOPPING_POS), None, None, "shopper"),
    """{"name":"TInstallment","channel":"TCB_ONLINE","ssoId":"customer"}""" ->
      TInstallment(Some(TInstallmentChannel.TCB_ONLINE), None, None, "customer")
  )

  def spec = suite("Domain models in the V2 adapter")(
    test("round-trips the existing discriminator and string enums for every interface") {
      checkAll(Gen.fromIterable(variants)) { (wire, domain) =>
        assertTrue(
          wire.fromJson[InterfaceType] == Right(domain),
          domain.toJson.fromJson[Json] == wire.fromJson[Json]
        )
      }
    },
    test("preserves the typed interface and the precedence of optional routing values") {
      val wire = """{
        "amount": 1000,
        "interface": {"name": "DB", "channel": "Empty", "ssoId": "interface"},
        "partner": {"channel": "ONLINE"},
        "additionalFields": {"channel": "OFFLINE", "platform": "web", "sso_id": "fallback"}
      }"""
      val context = wire.fromJson[ProductSelectionRequestV2].map(V2DecisionMapper.selectionContext)
      assertTrue(
        context.map(_.interfaceType) == Right(Some(DB(Some(DBChannel.Empty), None, None, "interface"))),
        context.map(_.channel) == Right(Some("ONLINE")),
        context.map(_.platform) == Right(Some("web")),
        context.map(_.ssoId) == Right(Some("interface"))
      )
    },
    test("maps tariff settings and term type directly to the typed offer") {
      val wire = """{
        "strategyId": "npv-cutoff",
        "ssoId": "request",
        "interface": {"name": "TInstallment", "channel": "TCB_ONLINE", "ssoId": "interface"},
        "bnplOffers": [{
          "offerId": "offer-1",
          "maxTermType": "MONTH",
          "tariffSettings": {"baseRate": 1.25, "reverseCommission": 2, "partnerCommissionType": "fixed"}
        }]
      }"""
      val input = wire.fromJson[OfferProcessingRequestV2].map(V2DecisionMapper.processingInput)
      assertTrue(
        input.map(_._1.channel) == Right(Some("TCB_ONLINE")),
        input.map(_._1.ssoId) == Right(Some("request")),
        input.map(_._2.head.maxTermType) == Right(Some(TermType.MONTH)),
        input.map(_._2.head.tariffSettings) == Right(Some(TariffSettings(BigDecimal("1.25"), BigDecimal(2), "fixed")))
      )
    }
  )
