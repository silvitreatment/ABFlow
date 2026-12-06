package abflow.adapters.http

import sttp.tapir.Schema
import sttp.tapir.generic.Configuration
import zio.json.{JsonCodec, jsonDiscriminator}

enum DolyameChannel derives JsonCodec, Schema:
  case Online, Offline

enum DolyameSubChannel derives JsonCodec, Schema:
  case Empty

enum DBChannel derives JsonCodec, Schema:
  case Empty

enum DBSubChannel derives JsonCodec, Schema:
  case Empty

enum DBPlatform derives JsonCodec, Schema:
  case Empty

enum ShoppingChannel derives JsonCodec, Schema:
  case Empty, SHOPPING_POS

enum ShoppingSubChannel derives JsonCodec, Schema:
  case Empty

enum ShoppingPlatform derives JsonCodec, Schema:
  case Empty

enum TInstallmentChannel derives JsonCodec, Schema:
  case Empty, TCB_ONLINE

enum TInstallmentSubChannel derives JsonCodec, Schema:
  case Empty

enum TInstallmentPlatform derives JsonCodec, Schema:
  case Empty

@jsonDiscriminator("name")
sealed trait InterfaceType derives JsonCodec

object InterfaceType:
  private given Configuration = Configuration.default.withDiscriminator("name")
  given Schema[InterfaceType] = Schema.derived

  final case class Dolyame(
      channel: Option[DolyameChannel],
      subChannel: Option[DolyameSubChannel]
  ) extends InterfaceType derives JsonCodec, Schema

  final case class DB(
      channel: Option[DBChannel],
      subChannel: Option[DBSubChannel],
      platform: Option[DBPlatform],
      ssoId: String
  ) extends InterfaceType derives JsonCodec, Schema

  final case class Shopping(
      channel: Option[ShoppingChannel],
      subChannel: Option[ShoppingSubChannel],
      platform: Option[ShoppingPlatform],
      ssoId: String
  ) extends InterfaceType derives JsonCodec, Schema

  final case class TInstallment(
      channel: Option[TInstallmentChannel],
      subChannel: Option[TInstallmentSubChannel],
      platform: Option[TInstallmentPlatform],
      ssoId: String
  ) extends InterfaceType derives JsonCodec, Schema
