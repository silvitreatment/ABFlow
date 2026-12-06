package abflow.service

import abflow.domain.{DecisionError, Offer, Processing, RequestContext, Selection, StrategyRef}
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
