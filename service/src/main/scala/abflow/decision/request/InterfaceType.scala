package abflow.decision.request

enum DolyameChannel:
  case Online, Offline

enum DolyameSubChannel:
  case Empty

enum DBChannel:
  case Empty

enum DBSubChannel:
  case Empty

enum DBPlatform:
  case Empty

enum ShoppingChannel:
  case Empty, SHOPPING_POS

enum ShoppingSubChannel:
  case Empty

enum ShoppingPlatform:
  case Empty

enum TInstallmentChannel:
  case Empty, TCB_ONLINE

enum TInstallmentSubChannel:
  case Empty

enum TInstallmentPlatform:
  case Empty

sealed trait InterfaceType:
  def kind: InterfaceKind = this match
    case _: Dolyame => InterfaceKind.DOLYAME
    case _: DB => InterfaceKind.DB
    case _: Shopping => InterfaceKind.SHOPPING
    case _: TInstallment => InterfaceKind.T_INSTALLMENT

final case class Dolyame(
    channel: Option[DolyameChannel],
    subChannel: Option[DolyameSubChannel]
) extends InterfaceType

final case class DB(
    channel: Option[DBChannel],
    subChannel: Option[DBSubChannel],
    platform: Option[DBPlatform],
    ssoId: String
) extends InterfaceType

final case class Shopping(
    channel: Option[ShoppingChannel],
    subChannel: Option[ShoppingSubChannel],
    platform: Option[ShoppingPlatform],
    ssoId: String
) extends InterfaceType

final case class TInstallment(
    channel: Option[TInstallmentChannel],
    subChannel: Option[TInstallmentSubChannel],
    platform: Option[TInstallmentPlatform],
    ssoId: String
) extends InterfaceType
