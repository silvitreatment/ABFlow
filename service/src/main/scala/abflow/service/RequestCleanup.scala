package abflow.service

import zio.UIO

trait RequestCleanup:
  def purgeExpired: UIO[Unit]
