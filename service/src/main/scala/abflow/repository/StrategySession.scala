package abflow.repository

import abflow.domain.{OfferDecision, SelectedProduct, StrategyScript}
import zio.Task

trait StrategySession:
  def isApplicable(script: StrategyScript): Task[Boolean]
  def selectProducts(script: StrategyScript, maxRows: Int): Task[Vector[SelectedProduct]]
  def processOffers(script: StrategyScript, maxRows: Int): Task[Vector[OfferDecision]]
  def updateOffers(decisions: Vector[OfferDecision]): Task[Unit]
