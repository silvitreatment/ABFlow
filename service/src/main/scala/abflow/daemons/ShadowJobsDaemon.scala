package abflow.daemons

import abflow.config.ShadowConfig
import abflow.service.{ShadowJobs, ShadowJobsImpl}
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
