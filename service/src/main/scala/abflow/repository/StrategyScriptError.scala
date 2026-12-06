package abflow.repository

import abflow.domain.StrategyScript

final case class StrategyScriptError(script: StrategyScript, detail: String)
    extends RuntimeException(s"${script.kind} ${script.file}: $detail")
