package abflow.daemons

import abflow.config.RegistryConfig
import abflow.repository.StrategyRepository
import abflow.service.{StrategyRegistry, StrategyRegistryImpl}
import zio.*

object StrategyRefreshDaemon:
  val layer: ZLayer[StrategyRepository & RegistryConfig, Nothing, StrategyRegistry] =
    ZLayer.scoped {
      for
        repository <- ZIO.service[StrategyRepository]
        config <- ZIO.service[RegistryConfig]
        registry <- StrategyRegistryImpl.make(repository, config)
        _ <- registry.refresh.repeat(Schedule.spaced(config.refreshInterval)).forkScoped
      yield registry
    }
