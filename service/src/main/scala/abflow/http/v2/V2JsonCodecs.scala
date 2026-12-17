package abflow.http.v2

import abflow.decision.offer.{OfferStatus, TariffSettings}
import abflow.decision.product.{ProductType, TermType}
import sttp.tapir.Schema
import zio.json.*

private[v2] object V2JsonCodecs:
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
  given JsonCodec[TariffSettings] = DeriveJsonCodec.gen[TariffSettings]
  given Schema[TariffSettings] = Schema.derived[TariffSettings]
