package abflow.service

import abflow.domain.{Offer, RequestContext}
import zio.UIO

trait CutoffService:
  def resolve(context: RequestContext, offers: Vector[Offer]): UIO[Vector[Offer]]
