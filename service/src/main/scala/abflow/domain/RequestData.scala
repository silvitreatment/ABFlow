package abflow.domain

import java.util.UUID
import zio.json.ast.Json

final case class RequestData(
    id: UUID,
    context: RequestContext,
    offers: Vector[Offer],
    dcoResults: Json
)
