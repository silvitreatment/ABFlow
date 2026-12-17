package abflow.daemons

import abflow.config.CleanupConfig
import abflow.repository.{DeletedRequests, RequestCleanupRepository}
import abflow.service.RequestCleanup
import zio.*
import zio.test.*

object RequestCleanupDaemonSpec extends ZIOSpecDefault:
  def spec = test("cleanup starts immediately, drains full batches and runs again on schedule") {
    for
      calls <- Ref.make(Vector.empty[(Int, Int)])
      repository: RequestCleanupRepository = (retention, batch) =>
        calls.updateAndGet(_ :+ (retention -> batch)).map { attempts =>
          if attempts.size == 1 then DeletedRequests(batch.toLong, 0) else DeletedRequests(0, 0)
        }
      _ <- ZLayer.make[RequestCleanup](
        RequestCleanupDaemon.layer,
        ZLayer.succeed(repository),
        ZLayer.succeed(CleanupConfig(30.seconds, 180, 10, 5.seconds))
      ).build
      _ <- TestClock.adjust(1.second)
      initial <- calls.get
      _ <- TestClock.adjust(28.seconds)
      beforeNext <- calls.get
      _ <- TestClock.adjust(1.second)
      next <- calls.get
    yield assertTrue(initial == Vector(180 -> 10, 180 -> 10), beforeNext == initial, next == initial :+ (180 -> 10))
  }
