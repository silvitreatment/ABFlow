package abflow.repository

import abflow.domain.RequestData
import zio.Task

trait StrategyExecutionRepository:
  def run[A](request: RequestData)(evaluate: StrategySession => Task[A]): Task[A]
