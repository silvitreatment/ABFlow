package abflow.decision.selection

import abflow.decision.product.SelectedProduct
import abflow.strategy.StrategyRef
final case class Selection(strategy: StrategyRef, products: Vector[SelectedProduct])
