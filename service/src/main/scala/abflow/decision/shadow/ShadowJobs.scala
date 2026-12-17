package abflow.decision.shadow

import zio.UIO

trait ShadowJobs:
  def submit(job: UIO[Unit]): UIO[Unit]
