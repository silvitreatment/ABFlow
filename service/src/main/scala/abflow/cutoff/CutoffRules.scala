package abflow.cutoff

import abflow.decision.product.ProductType
import abflow.decision.request.InterfaceKind
import java.util.UUID

final case class PointCutoffKey(product: ProductType, point: UUID)

final case class CutoffScope(interface: Option[InterfaceKind], channel: Option[String])

final case class PointCutoffRules(values: Map[CutoffScope, Int]):
  def find(interface: Option[InterfaceKind], channel: Option[String]): Option[Int] =
    channel.flatMap { value =>
      interface.flatMap(kind => values.get(CutoffScope(Some(kind), Some(value))))
        .orElse(values.get(CutoffScope(None, Some(value))))
    }.orElse(values.get(CutoffScope(None, None)))

final case class CutoffDefaults(byProduct: Map[ProductType, Int], global: Option[Int]):
  def resolve(product: ProductType, incoming: Option[BigDecimal], fallback: BigDecimal): BigDecimal =
    byProduct.get(product).map(BigDecimal(_)).orElse(incoming).orElse(global.map(BigDecimal(_))).getOrElse(fallback)

object CutoffDefaults:
  val empty: CutoffDefaults = CutoffDefaults(Map.empty, None)
