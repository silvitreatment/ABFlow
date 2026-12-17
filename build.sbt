import scala.sys.process.Process

ThisBuild / scalaVersion := "3.3.8"
ThisBuild / organization := "abflow"
ThisBuild / publish / skip := true

lazy val zioVersion = "2.1.25"
lazy val doobieVersion = "1.0.0-RC12"
lazy val tapirVersion = "1.13.12"

lazy val dist = taskKey[File]("Assemble the service and its runtime JARs")
lazy val strategyBundle = taskKey[File]("Validate and bundle the example strategy")

lazy val db = project.in(file("db")).settings(
  exportJars := true,
  libraryDependencies ++= Seq(
    "dev.zio" %% "zio" % zioVersion,
    "dev.zio" %% "zio-interop-cats" % "23.1.0.15",
    "org.tpolecat" %% "doobie-postgres" % doobieVersion,
    "org.tpolecat" %% "doobie-hikari" % doobieVersion
  ),
  Compile / packageBin / mappings ++= {
    val directory = baseDirectory.value
    val migrations = (directory / "migrations" ** "*.sql").get
    migrations.map(file => file -> s"migrations/${file.getName}") ++
      Seq("roles.sql", "upgrade_from_legacy.sql").map(name => directory / name -> name)
  }
)

lazy val service = project.in(file("service")).dependsOn(db).settings(
  exportJars := true,
  Compile / mainClass := Some("abflow.Main"),
  libraryDependencies ++= Seq(
    "io.scalaland" %% "chimney" % "1.11.0",
    "dev.zio" %% "zio" % zioVersion,
    "dev.zio" %% "zio-config-typesafe" % "4.0.6",
    "com.softwaremill.sttp.tapir" %% "tapir-zio-http-server" % tapirVersion,
    "com.softwaremill.sttp.tapir" %% "tapir-json-zio" % tapirVersion,
    "org.slf4j" % "slf4j-simple" % "1.7.36" % Runtime,
    "dev.zio" %% "zio-test-sbt" % zioVersion % Test
  ),
  testFrameworks += new TestFramework("zio.test.sbt.ZTestFramework")
)

lazy val strategyCi = Project("strategy-ci", file("strategy-ci")).settings(
  autoScalaLibrary := false,
  crossPaths := false,
  strategyBundle := {
    val directory = baseDirectory.value
    val output = target.value / "example-bundle.json"
    IO.createDirectory(output.getParentFile)
    val status = Process(
      Seq("python3", "strategy.py", "bundle", "example/strategy.json", output.getAbsolutePath),
      directory
    ).!
    if (status != 0) sys.error("The example strategy failed bundle validation")
    streams.value.log.info(s"Strategy bundle written to ${output.getAbsolutePath}")
    output
  },
  Test / test := { val _ = strategyBundle.value }
)

lazy val root = project.in(file(".")).aggregate(service, db, strategyCi).settings(
  name := "abflow",
  Compile / run / aggregate := false,
  Compile / run := (service / Compile / run).evaluated,
  dist := {
    val directory = target.value / "dist"
    val jars = (service / Runtime / fullClasspath).value.map(_.data)
    IO.delete(directory)
    jars.foreach(jar => IO.copyFile(jar, directory / jar.getName))
    directory
  }
)

addCommandAlias("build", ";compile;test;dist")
addCommandAlias("check", ";compile;test")
addCommandAlias("runDev", "service/run --env=dev")
addCommandAlias("runTest", "service/run --env=test")
addCommandAlias("runProd", "service/run --env=prod")
addCommandAlias("ciBundle", "strategy-ci/strategyBundle")
