package abflow.service

import abflow.domain.StrategySnapshot
import zio.IO

trait StrategyRegistry:
  def current: IO[StrategySnapshotUnavailable.type, StrategySnapshot]
