package abflow.service

import abflow.config.CleanupConfig
import abflow.repository.RequestCleanupRepository
import zio.*

final class RequestCleanupImpl private (repository: RequestCleanupRepository, config: CleanupConfig)
    extends RequestCleanup:
  def purgeExpired: UIO[Unit] =
    val batch = repository.deleteExpired(config.retentionSeconds, config.batchSize).tap { deleted =>
      ZIO.logDebug(s"Deleted ${deleted.offers} expired offers and ${deleted.contexts} expired contexts")
        .when(deleted.offers > 0 || deleted.contexts > 0)
    }
    DatabaseResilience.bounded("Delete expired request data", config.timeout) {
      batch.repeatWhile(deleted => deleted.offers == config.batchSize || deleted.contexts == config.batchSize)
    }.catchAll(error => ZIO.logWarning(error.getMessage)).unit

object RequestCleanupImpl:
  val layer: ZLayer[RequestCleanupRepository & CleanupConfig, Nothing, RequestCleanup] =
    ZLayer.scoped {
      for
        repository <- ZIO.service[RequestCleanupRepository]
        config <- ZIO.service[CleanupConfig]
        service = new RequestCleanupImpl(repository, config)
        _ <- service.purgeExpired.repeat(Schedule.spaced(config.interval)).forkScoped
      yield service
    }
