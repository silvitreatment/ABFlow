package abflow.strategy.execution

import abflow.strategy.StrategyScript

final case class StrategyScriptError(script: StrategyScript, detail: String)
    extends RuntimeException(s"${script.kind} ${script.file}: $detail")
