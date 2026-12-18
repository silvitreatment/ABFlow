package abflow.demo

import abflow.db.{DatabaseFailure, DatabaseResilience, PostgresFailure}
import doobie.*
import doobie.implicits.*
import doobie.postgres.implicits.*
import sttp.tapir.Schema
import zio.*
import zio.interop.catz.*
import zio.json.*
import zio.json.ast.Json

import java.time.OffsetDateTime
import java.util.UUID

object DemoExchange:
  private given Schema[Json] = Schema.any

final case class DemoExchange(
    observedAt: OffsetDateTime,
    requestId: UUID,
    flowId: UUID,
    scenario: String,
    endpoint: String,
    strategyId: Option[String],
    httpStatus: Option[Int],
    elapsedMs: Int,
    request: Json,
    response: Json
) derives JsonCodec, Schema

final class DemoTrafficRepository private (database: Transactor[Task]):
  private given Meta[Json] = Meta[String].tiemap(_.fromJson[Json])(_.toJson)

  def recent: IO[DatabaseFailure, Vector[DemoExchange]] =
    DatabaseResilience.bounded("Read demo traffic", 3.seconds) {
      sql"""
        SELECT observed_at, request_id, flow_id, scenario, endpoint, strategy_id,
               http_status::integer, elapsed_ms, request::text, response::text
        FROM demo.strategy_traffic
        ORDER BY observed_at DESC
        LIMIT 50
      """.query[DemoExchange].to[Vector].transact(database).mapError(PostgresFailure.from("Read demo traffic"))
    }

object DemoTrafficRepository:
  val layer: URLayer[Transactor[Task], DemoTrafficRepository] =
    ZLayer.fromFunction((database: Transactor[Task]) => new DemoTrafficRepository(database))
