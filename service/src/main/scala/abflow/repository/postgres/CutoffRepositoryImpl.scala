package abflow.repository.postgres

import abflow.domain.{CutoffKey, CutoffValues}
import abflow.repository.{CutoffRepository, DatabaseFailure}
import doobie.Transactor
import doobie.implicits.*
import doobie.postgres.implicits.*
import zio.*
import zio.interop.catz.*

final class CutoffRepositoryImpl private (xa: Transactor[Task]) extends CutoffRepository:
  def lookup(key: CutoffKey): IO[DatabaseFailure, CutoffValues] =
    sql"""
      SELECT configured_cutoff, default_cutoff
      FROM partner_settings.lookup_cutoff(${key.product.sqlName}, ${key.interface.map(_.toString)}, ${key.channel}, ${key.point})
    """.query[CutoffValues].unique.transact(xa).mapError(PostgresFailure.from("Read Cutoff rules"))

object CutoffRepositoryImpl:
  val layer: URLayer[Transactor[Task], CutoffRepository] =
    ZLayer.fromFunction((xa: Transactor[Task]) => new CutoffRepositoryImpl(xa))
