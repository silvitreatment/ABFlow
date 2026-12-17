package abflow.cutoff

import abflow.decision.offer.Offer
import abflow.decision.request.RequestContext
import zio.UIO

trait CutoffService:
  def resolve(context: RequestContext, offers: Vector[Offer]): UIO[Vector[Offer]]
