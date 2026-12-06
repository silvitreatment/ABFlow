package abflow.service

case object StrategySnapshotUnavailable extends Exception("Strategy snapshot is missing or stale")
