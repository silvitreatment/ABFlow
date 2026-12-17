package abflow.strategy.registry

case object StrategySnapshotUnavailable extends Exception("Strategy snapshot is missing or stale")
