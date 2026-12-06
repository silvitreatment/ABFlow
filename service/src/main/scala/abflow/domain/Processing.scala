package abflow.domain

final case class Processing(strategy: StrategyRef, decisions: Map[String, OfferDecision])
