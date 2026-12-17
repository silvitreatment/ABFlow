package abflow.strategy.execution

import abflow.decision.offer.OfferDecision
import abflow.decision.product.SelectedProduct
import abflow.strategy.StrategyScript
import zio.Task

trait StrategySession:
  def isApplicable(script: StrategyScript): Task[Boolean]
  def selectProducts(script: StrategyScript, maxRows: Int): Task[Vector[SelectedProduct]]
  def processOffers(script: StrategyScript, maxRows: Int): Task[Vector[OfferDecision]]
  def updateOffers(decisions: Vector[OfferDecision]): Task[Unit]
