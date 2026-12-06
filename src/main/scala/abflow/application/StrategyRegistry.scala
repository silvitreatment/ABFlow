package abflow.application

import abflow.domain.StrategySnapshot
import zio.*

trait StrategyRepository:
  def load: Task[StrategySnapshot]

trait StrategyRegistry:
  def current: IO[StrategyRegistry.Unavailable.type, StrategySnapshot]

object StrategyRegistry:
  case object Unavailable extends Exception("Strategy snapshot is missing or stale")

  def start(
      repository: StrategyRepository,
      refreshEvery: Duration,
      maxAge: Duration
  ): ZIO[Scope, Nothing, StrategyRegistry] =
    for
      state <- Ref.make(Option.empty[(StrategySnapshot, Long)])
      refresh = repository.load.zip(Clock.nanoTime).flatMap(latest => state.set(Some(latest))).catchAll { error =>
        val detail = error match
          case sql: java.sql.SQLException => s"SQLSTATE ${sql.getSQLState}"
          case _ => error.getClass.getSimpleName
        ZIO.logWarning(s"Strategy refresh failed ($detail)")
      }
      _ <- refresh.repeat(Schedule.spaced(refreshEvery)).forkScoped
    yield new StrategyRegistry:
      def current: IO[Unavailable.type, StrategySnapshot] =
        for
          now <- Clock.nanoTime
          latest <- state.get
          fresh <- ZIO.fromOption(latest.filter { (_, loadedAt) => now - loadedAt <= maxAge.toNanos })
            .orElseFail(Unavailable)
        yield fresh._1
