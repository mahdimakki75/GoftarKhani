pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
    ivy {
      name = "SherpaOnnxAndroidAar"
      url = uri("https://huggingface.co/csukuangfj/sherpa-onnx-libs/resolve/main/android/aar")
      patternLayout {
        artifact("[artifact]-[revision].[ext]")
      }
      metadataSources {
        artifact()
      }
      content {
        includeModule("com.k2fsa.sherpa", "sherpa-onnx")
      }
    }
  }
}

rootProject.name = "Goftarkhani"

include(":app")
