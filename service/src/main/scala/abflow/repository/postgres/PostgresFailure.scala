package abflow.repository.postgres

import abflow.repository.DatabaseFailure
import java.sql.{SQLException, SQLTransientException}

private[postgres] object PostgresFailure:
  def from(operation: String)(error: Throwable): DatabaseFailure =
    error match
      case sql: SQLException =>
        val state = Option(sql.getSQLState)
        val retryable = sql.isInstanceOf[SQLTransientException] || state.exists(code =>
          code.startsWith("08") || Set("40001", "40P01", "55P03", "57P01", "57P02", "57P03").contains(code)
        )
        DatabaseFailure(operation, state.fold(sql.getClass.getSimpleName)(code => s"SQLSTATE $code"), retryable)
      case _ => DatabaseFailure(operation, error.getClass.getSimpleName, retryable = false)
