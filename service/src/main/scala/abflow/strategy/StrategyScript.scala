package abflow.strategy

import java.time.OffsetDateTime

enum ScriptType:
  case IS_APPLICABLE, PRODUCT_SELECTION, OFFER_PROCESSING

final case class StrategyScript(
    kind: ScriptType,
    file: String,
    createdAt: OffsetDateTime,
    executionOrder: Int,
    sql: String
)
