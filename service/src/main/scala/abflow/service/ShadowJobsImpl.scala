package abflow.service

import abflow.config.ShadowConfig
import zio.*

final class ShadowJobsImpl private (queue: Queue[UIO[Unit]]) extends ShadowJobs:
  def submit(job: UIO[Unit]): UIO[Unit] =
    queue.offer(job).flatMap(accepted => ZIO.logWarning("Shadow strategy queue is full").unless(accepted)).unit

object ShadowJobsImpl:
  val layer: ZLayer[ShadowConfig, Nothing, ShadowJobs] =
    ZLayer.scoped {
      for
        config <- ZIO.service[ShadowConfig]
        queue <- ZIO.acquireRelease(Queue.dropping[UIO[Unit]](config.queueCapacity))(_.shutdown)
        _ <- ZIO.foreachDiscard(1 to config.workers) { _ =>
          queue.take.flatMap(identity).forever.forkScoped
        }
      yield new ShadowJobsImpl(queue)
    }
