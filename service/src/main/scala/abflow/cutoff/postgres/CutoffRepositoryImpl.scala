package abflow.cutoff.postgres

import abflow.cutoff.{CutoffDefaults, CutoffRepository, CutoffScope, PointCutoffKey, PointCutoffRules}
import abflow.db.{DatabaseFailure, PostgresFailure}
import abflow.decision.product.ProductType
import abflow.decision.request.InterfaceKind
import doobie.{Meta, Transactor}
import doobie.implicits.*
import doobie.postgres.implicits.*
import zio.*
import zio.interop.catz.*

final class CutoffRepositoryImpl private (xa: Transactor[Task]) extends CutoffRepository:
  private given Meta[InterfaceKind] = Meta[String].timap(InterfaceKind.valueOf)(_.toString)
  private given Meta[ProductType] = Meta[String].timap(ProductType.valueOf)(_.sqlName)

  def rulesForPoint(key: PointCutoffKey): IO[DatabaseFailure, PointCutoffRules] =
    sql"""
      SELECT interface::text, channel::text, cutoff_npv
      FROM partner_settings.cutoff_npv_settings
      WHERE point_id = ${key.point}
        AND product_type = CASE
          WHEN pg_input_is_valid(${key.product.sqlName}, 'partner_settings.cutoff_product_type')
          THEN CAST(${key.product.sqlName} AS partner_settings.cutoff_product_type)
        END
    """.query[(Option[InterfaceKind], Option[String], Int)].to[List].transact(xa)
      .map(rows => PointCutoffRules(rows.iterator.map { (interface, channel, cutoff) =>
        CutoffScope(interface, channel) -> cutoff
      }.toMap))
      .mapError(PostgresFailure.from("Read point Cutoff rules"))

  def defaults: IO[DatabaseFailure, CutoffDefaults] =
    sql"""
      SELECT product_type::text, cutoff_npv
      FROM partner_settings.cutoff_npv_settings
      WHERE interface IS NULL AND channel IS NULL AND point_id IS NULL
      UNION ALL
      SELECT NULL::text, cutoff_npv
      FROM partner_settings.cutoff_npv_default
      WHERE singleton
    """.query[(Option[ProductType], Int)].to[List].transact(xa)
      .map(rows => CutoffDefaults(
        rows.iterator.collect { case (Some(product), cutoff) => product -> cutoff }.toMap,
        rows.collectFirst { case (None, cutoff) => cutoff }
      ))
      .mapError(PostgresFailure.from("Read default Cutoff rules"))

object CutoffRepositoryImpl:
  val layer: URLayer[Transactor[Task], CutoffRepository] =
    ZLayer.fromFunction((xa: Transactor[Task]) => new CutoffRepositoryImpl(xa))
