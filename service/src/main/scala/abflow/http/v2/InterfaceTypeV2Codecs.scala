package abflow.http.v2

import abflow.decision.request.{DBChannel, DBPlatform, DBSubChannel, DolyameChannel, DolyameSubChannel, InterfaceType, ShoppingChannel, ShoppingPlatform, ShoppingSubChannel, TInstallmentChannel, TInstallmentPlatform, TInstallmentSubChannel}
import sttp.tapir.Schema
import sttp.tapir.generic.Configuration
import zio.json.*
import zio.json.JsonCodecConfiguration.SumTypeHandling.DiscriminatorField

private[v2] object InterfaceTypeV2Codecs:
  private given JsonCodec[DolyameChannel] = DeriveJsonCodec.gen[DolyameChannel]
  private given JsonCodec[DolyameSubChannel] = DeriveJsonCodec.gen[DolyameSubChannel]
  private given JsonCodec[DBChannel] = DeriveJsonCodec.gen[DBChannel]
  private given JsonCodec[DBSubChannel] = DeriveJsonCodec.gen[DBSubChannel]
  private given JsonCodec[DBPlatform] = DeriveJsonCodec.gen[DBPlatform]
  private given JsonCodec[ShoppingChannel] = DeriveJsonCodec.gen[ShoppingChannel]
  private given JsonCodec[ShoppingSubChannel] = DeriveJsonCodec.gen[ShoppingSubChannel]
  private given JsonCodec[ShoppingPlatform] = DeriveJsonCodec.gen[ShoppingPlatform]
  private given JsonCodec[TInstallmentChannel] = DeriveJsonCodec.gen[TInstallmentChannel]
  private given JsonCodec[TInstallmentSubChannel] = DeriveJsonCodec.gen[TInstallmentSubChannel]
  private given JsonCodec[TInstallmentPlatform] = DeriveJsonCodec.gen[TInstallmentPlatform]

  given JsonCodec[InterfaceType] =
    given JsonCodecConfiguration = JsonCodecConfiguration(sumTypeHandling = DiscriminatorField("name"))
    DeriveJsonCodec.gen[InterfaceType]

  private given Schema[DolyameChannel] = Schema.derived[DolyameChannel]
  private given Schema[DolyameSubChannel] = Schema.derived[DolyameSubChannel]
  private given Schema[DBChannel] = Schema.derived[DBChannel]
  private given Schema[DBSubChannel] = Schema.derived[DBSubChannel]
  private given Schema[DBPlatform] = Schema.derived[DBPlatform]
  private given Schema[ShoppingChannel] = Schema.derived[ShoppingChannel]
  private given Schema[ShoppingSubChannel] = Schema.derived[ShoppingSubChannel]
  private given Schema[ShoppingPlatform] = Schema.derived[ShoppingPlatform]
  private given Schema[TInstallmentChannel] = Schema.derived[TInstallmentChannel]
  private given Schema[TInstallmentSubChannel] = Schema.derived[TInstallmentSubChannel]
  private given Schema[TInstallmentPlatform] = Schema.derived[TInstallmentPlatform]

  given Schema[InterfaceType] =
    given Configuration = Configuration.default.withDiscriminator("name")
    Schema.derived[InterfaceType]
