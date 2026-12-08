package skiko

import jetbrains.buildServer.configs.kotlin.ParameterDisplay
import jetbrains.buildServer.configs.kotlin.Project
import jetbrains.buildServer.configs.kotlin.DslContext
import jetbrains.buildServer.configs.kotlin.projectFeatures.dockerRegistry

object Project : Project({
    description = "Skiko"

    vcsRoot(Vcs.Skiko)

    params {
        // Build infrastructure
        text("skiko.docker.fallback.tag", "master", label = "Docker fallback tag", allowEmpty = false)

        // Gradle build parameters
        text("skiko.gradle.parameters", "--info --full-stacktrace", allowEmpty = true)
        password("env.GRADLE_OPTS", "credentialsJSON:693c38e4-4a59-49c4-855b-0761daa8e117")

        // Publishing configuration
        text("skiko.release.version", "0.0.0", allowEmpty = true)
        checkbox("skiko.gradle.publishing.is.release", "false", label = "Release build",
            checked = "true", unchecked = "false")
        text("skiko.gradle.publishing.parameters", "-Pdeploy.version=%skiko.release.version% -Pdeploy.release=%skiko.gradle.publishing.is.release%", display = ParameterDisplay.HIDDEN, allowEmpty = true)
        text("skiko.gradle.publishing.tasks", "", allowEmpty = true)

        // Compose Repository (Space)
        text("env.COMPOSE_REPO_URL", "https://packages.jetbrains.team/maven/p/cmp/dev", display = ParameterDisplay.HIDDEN, readOnly = true)
        password("env.COMPOSE_REPO_USERNAME", "credentialsJSON:1807f2b0-86e7-4434-ba17-71960ffa55c4", display = ParameterDisplay.HIDDEN, readOnly = true)
        password("env.COMPOSE_REPO_KEY", "credentialsJSON:33320726-22d6-418d-8fae-ce48e0a88c40", display = ParameterDisplay.HIDDEN, readOnly = true)

        // Maven Central publishing
        checkbox("reverse.dep.*.skiko.release.central.enable", "false", label = "Create Maven Central Release",
            checked = "true", unchecked = "false")
        password("env.MAVEN_CENTRAL_USER", "credentialsJSON:aec906a2-09de-4b94-bfcf-9d262f9d6b9b", display = ParameterDisplay.HIDDEN, readOnly = true)
        password("env.MAVEN_CENTRAL_PASSWORD", "credentialsJSON:308f7186-6dbf-4dda-9845-d68b8a8acbf4", display = ParameterDisplay.HIDDEN, readOnly = true)
        password("env.MAVEN_CENTRAL_SIGN_KEY", "credentialsJSON:b4507031-8440-485d-b9b4-9140b19e85f8", display = ParameterDisplay.HIDDEN, readOnly = true)
        password("env.MAVEN_CENTRAL_SIGN_PASSWORD", "credentialsJSON:84ccab55-7c0f-4c57-beed-ad0c0fcbfba4", display = ParameterDisplay.HIDDEN, readOnly = true)

        // GitHub Release
        checkbox("reverse.dep.*.skiko.release.github.enable", "false", label = "Create GitHub Release",
            checked = "true", unchecked = "false")
        checkbox("skiko.release.github.prerelease", "false", display = ParameterDisplay.HIDDEN,
            checked = "true", unchecked = "false")
        password("env.SKIKO_GH_RELEASE_TOKEN", "credentialsJSON:1cf4488d-1abc-4b01-b652-0b536f71529b", display = ParameterDisplay.HIDDEN, readOnly = true)

        // Code signing
        text("jb.sign.host", DslContext.getParameter("skiko.sign.host"), display = ParameterDisplay.HIDDEN, readOnly = true)
        text("jb.sign.user", DslContext.getParameter("skiko.sign.user"), display = ParameterDisplay.HIDDEN, readOnly = true)
        password("jb.sign.token", "credentialsJSON:1487fc48-b149-494b-a125-12bf2e9a865d", display = ParameterDisplay.HIDDEN, readOnly = true)
    }

    features {
        feature {
            id = "PROJECT_EXT_3413"
            type = "Invitation"
            param("createdByUserId", DslContext.getParameter("skiko.invitation.createdByUserId"))
            param("invitationType", "joinProjectInvitation")
            param("roleId", DslContext.getParameter("skiko.invitation.roleId"))
            param("secure:token", "credentialsJSON:5e5ddbc6-2f7d-402b-bdd4-0bc35bd99bb7")
            param("name", "Join project")
            param("welcomeText", "You are invited to join the Skiko project")
            param("disabled", "false")
            param("multi", "true")
        }
        dockerRegistry {
            id = SkikoSpaceDockerConnectionId
            name = "Skiko Space Docker Registry"
            url = "https://$SkikoSpaceDockerRegistry"
            userName = DslContext.getParameter("skiko.space.docker.username")
            password = "credentialsJSON:8a658fbe-8b95-456e-b0e1-0495834345f4"
        }
    }

    subProject(skiko.build.Project)
    subProject(skiko.docker.Project)
    subProject(skiko.publish.Project)

    buildType(CheckReleaseVersion)
})
