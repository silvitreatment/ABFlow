package abflow.strategy.registry

import zio.IO

trait StrategyRegistry:
  def current: IO[StrategySnapshotUnavailable.type, StrategySnapshot]
