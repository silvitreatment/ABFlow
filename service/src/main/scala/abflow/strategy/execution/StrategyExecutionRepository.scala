package abflow.strategy.execution

import zio.Task

trait StrategyExecutionRepository:
  def run[A](request: StrategyRequest)(evaluate: StrategySession => Task[A]): Task[A]
