package abflow.daemons

import abflow.config.CleanupConfig
import abflow.repository.RequestCleanupRepository
import abflow.service.{RequestCleanup, RequestCleanupImpl}
import zio.*

object RequestCleanupDaemon:
  val layer: ZLayer[RequestCleanupRepository & CleanupConfig, Nothing, RequestCleanup] =
    ZLayer.scoped {
      for
        repository <- ZIO.service[RequestCleanupRepository]
        config <- ZIO.service[CleanupConfig]
        cleanup = new RequestCleanupImpl(repository, config)
        _ <- cleanup.purgeExpired.repeat(Schedule.spaced(config.interval)).forkScoped
      yield cleanup
    }
