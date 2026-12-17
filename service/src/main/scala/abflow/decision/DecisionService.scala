package abflow.decision

import abflow.decision.offer.Offer
import abflow.decision.processing.Processing
import abflow.decision.request.RequestContext
import abflow.decision.selection.Selection
import abflow.strategy.StrategyRef
import zio.{IO, UIO}

import java.util.UUID

trait DecisionService:
  def select(context: RequestContext, requestId: UUID): UIO[Selection]

  def process(
      strategyId: String,
      context: RequestContext,
      requestId: UUID,
      offers: Vector[Offer]
  ): IO[DecisionError, Processing]

object DecisionService:
  val Fallback: StrategyRef = StrategyRef("fallback", 0)
