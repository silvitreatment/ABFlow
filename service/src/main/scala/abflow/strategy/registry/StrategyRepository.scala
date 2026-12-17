package abflow.strategy.registry

import abflow.db.DatabaseFailure
import zio.IO

trait StrategyRepository:
  def load: IO[DatabaseFailure, StrategySnapshot]

