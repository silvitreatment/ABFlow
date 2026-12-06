package abflow.service

import abflow.config.RegistryConfig
import abflow.domain.StrategySnapshot
import abflow.repository.StrategyRepository
import zio.*

final class StrategyRegistryImpl private (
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

object StrategyRegistryImpl:
  val layer: ZLayer[StrategyRepository & RegistryConfig, Nothing, StrategyRegistry] =
    ZLayer.scoped {
      for
        repository <- ZIO.service[StrategyRepository]
        config <- ZIO.service[RegistryConfig]
        state <- Ref.make(Option.empty[(StrategySnapshot, Long)])
        refresh = DatabaseResilience.bounded("Load published strategies", config.loadTimeout)(repository.load).zip(Clock.nanoTime).flatMap(latest => state.set(Some(latest))).catchAll { error =>
          ZIO.logWarning(error.getMessage)
        }
        _ <- refresh.repeat(Schedule.spaced(config.refreshInterval)).forkScoped
      yield new StrategyRegistryImpl(state, config)
    }
