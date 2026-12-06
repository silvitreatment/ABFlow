package abflow.repository.postgres

import abflow.db.RuntimeTransaction
import abflow.domain.RequestData
import abflow.repository.{StrategyExecutionRepository, StrategySession}
import doobie.implicits.*
import zio.*
import zio.interop.catz.*

final class StrategyExecutionRepositoryImpl private (transaction: RuntimeTransaction)
    extends StrategyExecutionRepository:
  def run[A](request: RequestData)(evaluate: StrategySession => Task[A]): Task[A] =
    transaction.run { xa =>
      StrategyRequestSql.insert(request).transact(xa) *> evaluate(new StrategySessionImpl(xa))
    }

object StrategyExecutionRepositoryImpl:
  val layer: URLayer[RuntimeTransaction, StrategyExecutionRepository] =
    ZLayer.fromFunction((transaction: RuntimeTransaction) => new StrategyExecutionRepositoryImpl(transaction))
