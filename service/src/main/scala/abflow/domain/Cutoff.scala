package abflow.domain

import java.util.UUID

final case class CutoffKey(
    product: ProductType,
    interface: Option[Kind],
    channel: Option[String],
    point: Option[UUID]
)

final case class CutoffValues(configured: Option[Int], default: Option[Int]):
  def resolve(incoming: Option[BigDecimal], fallback: BigDecimal): BigDecimal =
    configured.map(BigDecimal(_)).orElse(incoming).orElse(default.map(BigDecimal(_))).getOrElse(fallback)
