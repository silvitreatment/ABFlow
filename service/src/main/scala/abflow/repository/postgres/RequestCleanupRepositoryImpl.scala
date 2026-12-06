package abflow.repository.postgres

import abflow.repository.{DatabaseFailure, DeletedRequests, RequestCleanupRepository}
import doobie.Transactor
import doobie.implicits.*
import zio.*
import zio.interop.catz.*

final class RequestCleanupRepositoryImpl private (xa: Transactor[Task]) extends RequestCleanupRepository:
  def deleteExpired(retentionSeconds: Int, batchSize: Int): IO[DatabaseFailure, DeletedRequests] =
    sql"""
      SELECT offers_deleted, contexts_deleted
      FROM strategy_runtime.purge_expired_requests($retentionSeconds, $batchSize)
    """.query[DeletedRequests].unique.transact(xa).mapError(PostgresFailure.from("Delete expired request data"))

object RequestCleanupRepositoryImpl:
  val layer: URLayer[Transactor[Task], RequestCleanupRepository] =
    ZLayer.fromFunction((xa: Transactor[Task]) => new RequestCleanupRepositoryImpl(xa))
