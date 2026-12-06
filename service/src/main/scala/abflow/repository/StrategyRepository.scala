package abflow.repository

import abflow.domain.StrategySnapshot
import zio.IO

trait StrategyRepository:
  def load: IO[DatabaseFailure, StrategySnapshot]

