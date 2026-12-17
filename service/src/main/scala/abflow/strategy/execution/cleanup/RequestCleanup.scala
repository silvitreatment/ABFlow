package abflow.strategy.execution.cleanup

import zio.UIO

trait RequestCleanup:
  def purgeExpired: UIO[Unit]
