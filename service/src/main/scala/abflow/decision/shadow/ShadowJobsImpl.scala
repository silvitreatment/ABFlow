package abflow.decision.shadow

import zio.*

final class ShadowJobsImpl private[shadow] (queue: Queue[UIO[Unit]]) extends ShadowJobs:
  def submit(job: UIO[Unit]): UIO[Unit] =
    queue.offer(job).flatMap(accepted => ZIO.logWarning("Shadow strategy queue is full").unless(accepted)).unit
