package abflow.service

import abflow.repository.DatabaseFailure
import zio.*

private[service] object DatabaseResilience:
  def bounded[A](operation: String, timeout: Duration)(effect: IO[DatabaseFailure, A]): IO[DatabaseFailure, A] =
    effect.retry(
      Schedule.recurWhile[DatabaseFailure](_.retryable) &&
        Schedule.exponential(100.millis).jittered &&
        Schedule.recurs(2)
    ).disconnect.timeoutFail(DatabaseFailure(operation, "time budget exceeded", retryable = false))(timeout)
