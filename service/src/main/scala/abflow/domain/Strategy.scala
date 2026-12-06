package abflow.domain

import java.time.OffsetDateTime

final case class StrategyRef(id: String, version: Int)

enum StrategyMode:
  case Shadow, Enabled

enum ScriptType:
  case IS_APPLICABLE, PRODUCT_SELECTION, OFFER_PROCESSING

final case class StrategyScript(
    kind: ScriptType,
    file: String,
    createdAt: OffsetDateTime,
    executionOrder: Int,
    sql: String
)

final case class Strategy(
    ref: StrategyRef,
    mode: StrategyMode,
    dcoKeys: Vector[String],
    scripts: Vector[StrategyScript]
)

final case class StrategySnapshot(strategies: Vector[Strategy])
