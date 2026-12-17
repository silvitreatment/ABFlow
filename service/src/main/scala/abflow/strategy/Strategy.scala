package abflow.strategy

final case class StrategyRef(id: String, version: Int)

enum StrategyMode:
  case Shadow, Enabled

final case class Strategy(
    ref: StrategyRef,
    mode: StrategyMode,
    dcoKeys: Vector[String],
    scripts: Vector[StrategyScript]
)
