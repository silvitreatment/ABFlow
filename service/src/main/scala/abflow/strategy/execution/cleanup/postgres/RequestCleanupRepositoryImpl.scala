package abflow.strategy.execution.cleanup.postgres

import abflow.db.{DatabaseFailure, PostgresFailure}
import abflow.strategy.execution.cleanup.{DeletedRequests, RequestCleanupRepository}
import doobie.Transactor
import doobie.implicits.*
import zio.*
import zio.interop.catz.*

final class RequestCleanupRepositoryImpl private (xa: Transactor[Task]) extends RequestCleanupRepository:
  def deleteExpired(retentionSeconds: Int, batchSize: Int): IO[DatabaseFailure, DeletedRequests] =
    val retention = retentionSeconds.max(1)
    val limit = batchSize.max(1).min(10000)
    sql"""
      WITH expired_offers AS (
        SELECT workspace, id, offer_id
        FROM strategy_runtime.strategy_offer
        WHERE created_at < statement_timestamp() - make_interval(secs => $retention)
        ORDER BY created_at
        LIMIT $limit
        FOR UPDATE SKIP LOCKED
      ),
      deleted_offers AS (
        DELETE FROM strategy_runtime.strategy_offer o
        USING expired_offers e
        WHERE (o.workspace, o.id, o.offer_id) = (e.workspace, e.id, e.offer_id)
        RETURNING 1
      ),
      expired_contexts AS (
        SELECT workspace, id
        FROM strategy_runtime.strategy_context
        WHERE created_at < statement_timestamp() - make_interval(secs => $retention)
        ORDER BY created_at
        LIMIT $limit
        FOR UPDATE SKIP LOCKED
      ),
      deleted_contexts AS (
        DELETE FROM strategy_runtime.strategy_context c
        USING expired_contexts e
        WHERE (c.workspace, c.id) = (e.workspace, e.id)
        RETURNING 1
      )
      SELECT (SELECT count(*) FROM deleted_offers), (SELECT count(*) FROM deleted_contexts)
    """.query[DeletedRequests].unique.transact(xa).mapError(PostgresFailure.from("Delete expired request data"))

object RequestCleanupRepositoryImpl:
  val layer: URLayer[Transactor[Task], RequestCleanupRepository] =
    ZLayer.fromFunction((xa: Transactor[Task]) => new RequestCleanupRepositoryImpl(xa))
