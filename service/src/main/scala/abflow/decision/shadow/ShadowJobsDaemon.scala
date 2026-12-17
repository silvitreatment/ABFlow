package abflow.decision.shadow

import zio.*

object ShadowJobsDaemon:
  val layer: ZLayer[ShadowConfig, Nothing, ShadowJobs] =
    ZLayer.scoped {
      for
        config <- ZIO.service[ShadowConfig]
        queue <- ZIO.acquireRelease(Queue.dropping[UIO[Unit]](config.queueCapacity))(_.shutdown)
        _ <- ZIO.foreachDiscard(1 to config.workers) { _ =>
          queue.take.flatMap(identity).repeat(Schedule.forever).forkScoped
        }
      yield new ShadowJobsImpl(queue)
    }
