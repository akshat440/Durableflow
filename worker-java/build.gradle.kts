plugins { application }
java { toolchain { languageVersion.set(JavaLanguageVersion.of(21)) } }
repositories { mavenCentral() }
dependencies { implementation("com.fasterxml.jackson.core:jackson-databind:2.17.2") }
application { mainClass.set("dev.durableflow.worker.Worker") }
