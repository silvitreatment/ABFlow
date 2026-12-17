package abflow.strategy.execution

import abflow.decision.offer.Offer
import abflow.decision.request.RequestContext
import java.util.UUID
import zio.json.ast.Json

final case class StrategyRequest(
    id: UUID,
    context: RequestContext,
    offers: Vector[Offer],
    dcoResults: Json
)
