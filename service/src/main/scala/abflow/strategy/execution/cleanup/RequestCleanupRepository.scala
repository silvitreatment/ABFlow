package abflow.strategy.execution.cleanup

import abflow.db.DatabaseFailure
import zio.IO

trait RequestCleanupRepository:
  def deleteExpired(retentionSeconds: Int, batchSize: Int): IO[DatabaseFailure, DeletedRequests]

final case class DeletedRequests(offers: Long, contexts: Long)
