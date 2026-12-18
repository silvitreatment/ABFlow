package abflow.decision.shadow

import zio.*

object ShadowJobsDaemon:
  val layer: ZLayer[ShadowConfig, Nothing, ShadowJobs] =
    ZLayer.scoped {
      for
        config <- ZIO.service[ShadowConfig]
        queue <- ZIO.acquireRelease(Queue.dropping[UIO[Unit]](config.queueCapacity))(_.shutdown)
        _ <- ZIO.foreachDiscard(1 to config.workers) { _ =>
          queue.take.flatten.forever.forkScoped
        }
      yield (job: UIO[Unit]) =>
        queue.offer(job).flatMap(accepted => ZIO.logWarning("Shadow strategy queue is full").unless(accepted)).unit
    }
