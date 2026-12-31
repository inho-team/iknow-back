package run.iknow.back.gradle;

import java.util.List;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.tasks.compile.JavaCompile;

public final class JavaConventionsPlugin implements Plugin<Project> {
    @Override
    public void apply(Project project) {
        if (project.getExtensions().getExtraProperties().has("iknowQualityScript")) {
            project.apply(java.util.Map.of("from", project.property("iknowQualityScript")));
        }
        project.getPlugins().withType(JavaPlugin.class).configureEach(javaPlugin -> project.getTasks()
                .withType(JavaCompile.class)
                .configureEach(
                        compile -> compile.getOptions().getCompilerArgs().addAll(List.of("-Xlint:all", "-Werror"))));
    }
}
