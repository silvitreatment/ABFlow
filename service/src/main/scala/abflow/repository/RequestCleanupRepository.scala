package abflow.repository

import zio.IO

trait RequestCleanupRepository:
  def deleteExpired(retentionSeconds: Int, batchSize: Int): IO[DatabaseFailure, DeletedRequests]

final case class DeletedRequests(offers: Long, contexts: Long)
