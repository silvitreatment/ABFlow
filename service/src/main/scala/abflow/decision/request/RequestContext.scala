package abflow.decision.request

import abflow.decision.product.ProductType
import zio.json.ast.Json

final case class RequestContext(
    amount: Option[BigDecimal],
    interfaceType: Option[InterfaceType],
    channel: Option[String],
    subChannel: Option[String],
    platform: Option[String],
    ssoId: Option[String],
    pointId: Option[String],
    products: Vector[ProductType],
    allowClientCommission: Option[Boolean],
    additionalFields: Map[String, String],
    partner: Option[Json],
    partnerCrmId: Option[String]
)
