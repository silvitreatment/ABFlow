package abflow.daemons

import abflow.config.ShadowConfig
import abflow.service.ShadowJobs
import zio.*
import zio.test.*

object ShadowJobsDaemonSpec extends ZIOSpecDefault:
  def spec = test("the worker takes consecutive jobs as soon as the queue has them") {
    for
      env <- (ZLayer.succeed(ShadowConfig(queueCapacity = 2, workers = 1)) >>> ShadowJobsDaemon.layer).build
      queue = env.get[ShadowJobs]
      first <- Promise.make[Nothing, Unit]
      second <- Promise.make[Nothing, Unit]
      before <- Clock.nanoTime
      _ <- queue.submit(first.succeed(()).unit)
      _ <- first.await
      _ <- queue.submit(second.succeed(()).unit)
      _ <- second.await
      after <- Clock.nanoTime
    yield assertTrue(after == before)
  } @@ TestAspect.timeout(5.seconds)
