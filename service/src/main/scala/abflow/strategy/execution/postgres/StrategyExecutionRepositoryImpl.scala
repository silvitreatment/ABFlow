package abflow.strategy.execution.postgres

import abflow.db.RuntimeTransaction
import abflow.strategy.execution.{StrategyRequest, StrategyExecutionRepository, StrategySession}
import doobie.implicits.*
import zio.*
import zio.interop.catz.*

final class StrategyExecutionRepositoryImpl private (transaction: RuntimeTransaction)
    extends StrategyExecutionRepository:
  def run[A](request: StrategyRequest)(evaluate: StrategySession => Task[A]): Task[A] =
    transaction.run { xa =>
      StrategyRequestSql.insert(request).transact(xa) *> evaluate(new StrategySessionImpl(xa, request.id))
    }

object StrategyExecutionRepositoryImpl:
  val layer: URLayer[RuntimeTransaction, StrategyExecutionRepository] =
    ZLayer.fromFunction((transaction: RuntimeTransaction) => new StrategyExecutionRepositoryImpl(transaction))
