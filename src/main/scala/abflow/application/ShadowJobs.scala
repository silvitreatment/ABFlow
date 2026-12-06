package abflow.application

import zio.*

final class ShadowJobs private (queue: Queue[UIO[Unit]]):
  def submit(job: UIO[Unit]): UIO[Unit] =
    queue.offer(job).flatMap(accepted => ZIO.logWarning("Shadow strategy queue is full").unless(accepted)).unit

object ShadowJobs:
  def start(capacity: Int, workers: Int): ZIO[Scope, Nothing, ShadowJobs] =
    for
      queue <- ZIO.acquireRelease(Queue.dropping[UIO[Unit]](capacity))(_.shutdown)
      _ <- ZIO.foreachDiscard(1 to workers) { _ =>
        queue.take.flatMap(identity).forever.forkScoped
      }
    yield new ShadowJobs(queue)
