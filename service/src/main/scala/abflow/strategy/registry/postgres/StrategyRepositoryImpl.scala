package abflow.strategy.registry.postgres

import abflow.db.{DatabaseFailure, PostgresFailure}
import abflow.strategy.{ScriptType, Strategy, StrategyMode, StrategyRef, StrategyScript}
import abflow.strategy.registry.{StrategyRepository, StrategySnapshot}
import doobie.*
import doobie.implicits.*
import doobie.postgres.implicits.*
import io.scalaland.chimney.dsl.*
import zio.*
import zio.interop.catz.*

import java.time.OffsetDateTime

final class StrategyRepositoryImpl private (xa: Transactor[Task]) extends StrategyRepository:
  private final case class Row(
      id: String,
      version: Int,
      mode: String,
      dcoKeys: List[String],
      scriptType: String,
      file: String,
      createdAt: OffsetDateTime,
      executionOrder: Int,
      sql: String
  ):
    def script: StrategyScript =
      this.into[StrategyScript]
        .withFieldComputed(_.kind, row => ScriptType.valueOf(row.scriptType))
        .transform

  def load: IO[DatabaseFailure, StrategySnapshot] =
    sql"""
      SELECT s.id, s.active_version, s.mode::text, v.dco_keys,
             script.script_type::text, script.script_file, script.created_at, script.execution_order, script.script_sql
      FROM registry.sql_strategies AS s
      JOIN registry.sql_strategy_versions AS v ON v.strategy_id = s.id AND v.version = s.active_version
      JOIN registry.sql_strategy_scripts AS script ON script.strategy_id = s.id AND script.version = s.active_version
      WHERE s.mode <> 'disabled' AND script.enabled
      ORDER BY s.id, script.execution_order, script.created_at, script.id
    """.query[Row].to[Vector].transact(xa).mapError(PostgresFailure.from("Load published strategies")).map { rows =>
      val strategies = rows.groupBy(_.id).valuesIterator.map { strategyRows =>
        val first = strategyRows.head
        val mode = if first.mode == "enabled" then StrategyMode.Enabled else StrategyMode.Shadow
        Strategy(StrategyRef(first.id, first.version), mode, first.dcoKeys.toVector, strategyRows.map(_.script))
      }.toVector
      StrategySnapshot(strategies.sortBy(_.ref.id))
    }

object StrategyRepositoryImpl:
  val layer: URLayer[Transactor[Task], StrategyRepository] =
    ZLayer.fromFunction((xa: Transactor[Task]) => new StrategyRepositoryImpl(xa))
