package abflow.service

import abflow.config.RegistryConfig
import abflow.domain.StrategySnapshot
import abflow.repository.StrategyRepository
import zio.*

final class StrategyRegistryImpl private (
    repository: StrategyRepository,
    state: Ref[Option[(StrategySnapshot, Long)]],
    config: RegistryConfig
) extends StrategyRegistry:
  def current: IO[StrategySnapshotUnavailable.type, StrategySnapshot] =
    for
      now <- Clock.nanoTime
      latest <- state.get
      fresh <- ZIO.fromOption(latest.filter { (_, loadedAt) => now - loadedAt <= config.maxSnapshotAge.toNanos })
        .orElseFail(StrategySnapshotUnavailable)
    yield fresh._1

  private[abflow] def refresh: UIO[Unit] =
    DatabaseResilience.bounded("Load published strategies", config.loadTimeout)(repository.load)
      .zip(Clock.nanoTime)
      .flatMap(latest => state.set(Some(latest)))
      .catchAll(error => ZIO.logWarning(error.getMessage))

object StrategyRegistryImpl:
  private[abflow] def make(repository: StrategyRepository, config: RegistryConfig): UIO[StrategyRegistryImpl] =
    Ref.make(Option.empty[(StrategySnapshot, Long)]).map(new StrategyRegistryImpl(repository, _, config))
