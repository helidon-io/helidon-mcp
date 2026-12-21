/*
 * Copyright (c) 2026 Oracle and/or its affiliates.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.helidon.extensions.mcp.tests.declarative;

import java.net.URI;
import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

import io.helidon.common.GenericType;
import io.helidon.common.Weight;
import io.helidon.common.Weighted;
import io.helidon.extensions.mcp.server.Mcp;
import io.helidon.extensions.mcp.tests.declarative.model.ReservedOption;
import io.helidon.json.JsonParser;
import io.helidon.json.binding.JsonDeserializer;
import io.helidon.json.schema.JsonSchema;
import io.helidon.json.schema.Schema;
import io.helidon.json.schema.spi.JsonSchemaProvider;
import io.helidon.service.registry.Service;

@Mcp.Server
@Mcp.Path("/enum-inputs")
@Mcp.Stateless
class McpEnumInputsServer {
    @Mcp.Tool("Create a project for the selected Helidon flavor")
    String createProject(String projectName, @Mcp.Description("Choose \"SE\" or \"MP\"\tby name") HelidonFlavor flavor) {
        return projectName + ":" + (flavor == null ? "unspecified" : flavor.name());
    }

    @Mcp.Tool("Select a required Helidon flavor")
    String requiredFlavor(@Mcp.Required HelidonFlavor flavor) {
        return flavor == null ? "unspecified" : flavor.name();
    }

    @Mcp.Tool("Select required Helidon flavors")
    String requiredFlavors(@Mcp.Required List<HelidonFlavor> flavors) {
        return flavors.stream().map(HelidonFlavor::name).collect(Collectors.joining(","));
    }

    @Mcp.Tool("Select a day of the week")
    String day(DayOfWeek day) {
        return day.name();
    }

    @Mcp.Tool("Select multiple Helidon flavors")
    String flavors(@Mcp.Description("Helidon flavors") List<HelidonFlavor> flavors) {
        return flavors.stream().map(HelidonFlavor::name).collect(Collectors.joining(","));
    }

    @Mcp.Tool("Select an array of Helidon flavors")
    String flavorArray(@Mcp.Description("Helidon flavors") HelidonFlavor[] flavors) {
        return flavors == null ? "unspecified"
                : Arrays.stream(flavors)
                        .map(flavor -> flavor == null ? "unspecified" : flavor.name())
                        .collect(Collectors.joining(","));
    }

    @Mcp.Tool("Select a collection of Helidon flavors")
    String flavorCollection(@Mcp.Description("Helidon flavors") Collection<HelidonFlavor> flavors) {
        return flavors.stream().map(HelidonFlavor::name).collect(Collectors.joining(","));
    }

    @Mcp.Tool("Select a delivery mode")
    String delivery(Delivery mode, List<Delivery> alternatives) {
        return mode.name() + ":" + alternatives.stream().map(Delivery::name).collect(Collectors.joining(","));
    }

    @Mcp.Tool("Select a deployment environment")
    String deployment(Deployment deployment) {
        return deployment == null ? "unspecified" : deployment.name();
    }

    @Mcp.Tool("Describe the supplied deployment")
    String requiredDeployment(@Mcp.Required Deployment primary) {
        return deployment(primary);
    }

    @Mcp.Tool("Select deployment environments")
    String deploymentList(List<Deployment> deployments) {
        return deployments.stream().map(this::deployment).collect(Collectors.joining(","));
    }

    @Mcp.Tool("Select a primary deployment and alternatives")
    String deploymentPlan(Deployment primary, List<Deployment> alternatives, Deployment fallback) {
        return deployment(primary == null ? fallback : primary) + ":" + deploymentList(alternatives);
    }

    @Mcp.Tool("Select primary and fallback groups of deployment environments")
    String deploymentGroups(List<Deployment> primary, Deployment[] fallback) {
        return deploymentList(primary) + ":" + (fallback == null ? "unspecified" : deploymentArray(fallback));
    }

    @Mcp.Tool("Select an array of deployment environments")
    String deploymentArray(Deployment[] deployments) {
        return Arrays.stream(deployments).map(Deployment::name).collect(Collectors.joining(","));
    }

    @Mcp.Tool("Select deployment environments")
    String deploymentVarargs(Deployment... deployments) {
        return deploymentArray(deployments);
    }

    @Mcp.Tool("Report the supplied options")
    String emptyOptions(EmptyOption option, EmptyOption[] options, List<ReservedOption> reserved) {
        return (option == null ? "unspecified" : option.name()) + "," + Arrays.toString(options) + "," + reserved;
    }

    @Mcp.Tool("Report a reserved option")
    String reservedOption(ReservedOption option) {
        return option == null ? "unspecified" : option.name();
    }

    enum EmptyOption {
    }

    enum HelidonFlavor {
        SE,
        MP;

        @Override
        public String toString() {
            return "Helidon " + name();
        }
    }

    @JsonSchema.Schema
    enum Delivery {
        STANDARD,
        EXPRESS
    }

    @JsonSchema.Schema
    enum Deployment {
        DEVELOPMENT,
        PRODUCTION
    }

    @Service.Singleton
    @Service.NamedByType(Deployment.class)
    @Weight(Weighted.DEFAULT_WEIGHT + 1)
    static class DeploymentSchema implements JsonSchemaProvider {
        @Override
        public Class<?> schemaClass() {
            return Deployment.class;
        }

        @Override
        public String jsonSchema() {
            return schema().generate();
        }

        @Override
        public Schema schema() {
            return Schema.builder()
                    .id(URI.create("https://example.com/deployment"))
                    .rootObject(object -> object.title("Deployment environment")
                            .description("Deployment target")
                            .maxProperties(1))
                    .build();
        }
    }

    @Service.Singleton
    static class DeploymentDeserializer implements JsonDeserializer<Deployment> {
        @Override
        public GenericType<Deployment> type() {
            return GenericType.create(Deployment.class);
        }

        @Override
        public Deployment deserialize(JsonParser parser) {
            return Deployment.valueOf(parser.readJsonObject().stringValue("environment").orElseThrow());
        }
    }
}
