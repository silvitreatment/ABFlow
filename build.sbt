ThisBuild / scalaVersion := "3.3.8"
ThisBuild / organization := "abflow"

lazy val dist = taskKey[File]("Assemble the application and its runtime dependencies")

lazy val root = project.in(file(".")).settings(
  name := "abflow",
  Compile / mainClass := Some("abflow.Main"),
  libraryDependencies ++= Seq(
    "dev.zio" %% "zio" % "2.1.25",
    "dev.zio" %% "zio-interop-cats" % "23.1.0.15",
    "org.tpolecat" %% "doobie-postgres" % "1.0.0-RC12",
    "org.tpolecat" %% "doobie-hikari" % "1.0.0-RC12",
    "com.softwaremill.sttp.tapir" %% "tapir-zio-http-server" % "1.13.12",
    "com.softwaremill.sttp.tapir" %% "tapir-json-zio" % "1.13.12",
    "org.slf4j" % "slf4j-simple" % "1.7.36" % Runtime,
    "dev.zio" %% "zio-test-sbt" % "2.1.25" % Test
  ),
  testFrameworks += new TestFramework("zio.test.sbt.ZTestFramework"),
  dist := {
    val directory = target.value / "dist"
    val dependencies = (Runtime / externalDependencyClasspath).value.map(_.data)
    val application = (Compile / packageBin).value
    IO.delete(directory)
    (application +: dependencies).foreach(jar => IO.copyFile(jar, directory / jar.getName))
    directory
  }
)
