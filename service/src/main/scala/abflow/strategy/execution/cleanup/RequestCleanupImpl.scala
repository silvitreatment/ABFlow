package abflow.strategy.execution.cleanup

import abflow.db.DatabaseResilience
import zio.*

final class RequestCleanupImpl private[cleanup] (repository: RequestCleanupRepository, config: CleanupConfig)
    extends RequestCleanup:
  def purgeExpired: UIO[Unit] =
    val batch = repository.deleteExpired(config.retentionSeconds, config.batchSize).tap { deleted =>
      ZIO.logDebug(s"Deleted ${deleted.offers} expired offers and ${deleted.contexts} expired contexts")
        .when(deleted.offers > 0 || deleted.contexts > 0)
    }
    DatabaseResilience.bounded("Delete expired request data", config.timeout) {
      batch.repeatWhile(deleted => deleted.offers == config.batchSize || deleted.contexts == config.batchSize)
    }.catchAll(error => ZIO.logWarning(error.getMessage)).unit
