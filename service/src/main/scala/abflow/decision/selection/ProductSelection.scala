package abflow.decision.selection

import abflow.decision.product.ProductType
import abflow.strategy.{ScriptType, Strategy}
import abflow.strategy.execution.StrategySession
import zio.*

private[decision] object ProductSelection:
  def evaluate(
      session: StrategySession,
      strategy: Strategy,
      products: Vector[ProductType],
      maxRows: Int
  ): Task[Selection] =
    val scripts = strategy.scripts.filter(_.kind == ScriptType.PRODUCT_SELECTION)
    ZIO.foreach(scripts) { script =>
      session.selectProducts(script, maxRows)
    }.map { results =>
      val selected = results.flatten.filter(product => products.contains(product.productType)).distinct
      Selection(strategy.ref, selected)
    }
