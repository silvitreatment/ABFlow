package abflow

import abflow.service.{StrategyRegistry, StrategyRegistryImpl, StrategySnapshotUnavailable}
import abflow.config.RegistryConfig
import abflow.domain.StrategySnapshot
import abflow.repository.{DatabaseFailure, StrategyRepository}
import zio.*
import zio.test.*

object StrategyRegistrySpec extends ZIOSpecDefault:
  def spec = suite("Strategy registry")(
    test("expires a stale snapshot and recovers after successful polling") {
      val snapshot = StrategySnapshot(Vector.empty)
      for
        available <- Ref.make(true)
        repository = new StrategyRepository:
          def load: IO[DatabaseFailure, StrategySnapshot] =
            available.get.flatMap {
              case true => ZIO.succeed(snapshot)
              case false => ZIO.fail(DatabaseFailure("Load strategies", "database unavailable", retryable = false))
            }
        env <- ZLayer.make[StrategyRegistry](
          StrategyRegistryImpl.layer,
          ZLayer.succeed[StrategyRepository](repository),
          ZLayer.succeed(RegistryConfig(2.seconds, 5.seconds, 1.second))
        ).build
        registry = env.get[StrategyRegistry]
        _ <- TestClock.adjust(1.second)
        initial <- registry.current
        _ <- available.set(false)
        _ <- TestClock.adjust(6.seconds)
        stale <- registry.current.either
        _ <- available.set(true)
        _ <- TestClock.adjust(2.seconds)
        recovered <- registry.current
      yield assertTrue(initial == snapshot, stale == Left(StrategySnapshotUnavailable), recovered == snapshot)
    }
  )
