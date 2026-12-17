package abflow.decision.processing

import abflow.decision.offer.OfferDecision
import abflow.strategy.StrategyRef
final case class Processing(strategy: StrategyRef, decisions: Map[String, OfferDecision])
