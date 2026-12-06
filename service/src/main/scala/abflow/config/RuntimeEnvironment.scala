package abflow.config

enum RuntimeEnvironment(val profile: String):
  case Dev extends RuntimeEnvironment("dev")
  case Test extends RuntimeEnvironment("test")
  case Prod extends RuntimeEnvironment("prod")

object RuntimeEnvironment:
  def parse(raw: String): Either[IllegalArgumentException, RuntimeEnvironment] =
    values.find(_.profile == raw)
      .toRight(new IllegalArgumentException(s"Unknown environment '$raw'. Expected dev, test or prod."))
