/*
 * Copyright © 2025-2026 Callibrity, Inc. (contactus@callibrity.com)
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
package com.callibrity.mocapi.server.tools;

import static org.assertj.core.api.Assertions.assertThat;

import com.callibrity.mocapi.api.tools.McpTool;
import com.callibrity.mocapi.api.tools.McpToolParams;
import com.callibrity.mocapi.model.CallToolRequestParams;
import com.callibrity.mocapi.model.CallToolResult;
import com.callibrity.mocapi.server.mrtr.MrtrElicitationEngine;
import com.callibrity.mocapi.server.mrtr.RequestStateCodec;
import com.callibrity.mocapi.server.tools.schema.DefaultMethodSchemaGenerator;
import com.github.victools.jsonschema.generator.SchemaVersion;
import java.util.List;
import org.apache.commons.lang3.reflect.MethodUtils;
import org.junit.jupiter.api.DisplayNameGeneration;
import org.junit.jupiter.api.DisplayNameGenerator;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@DisplayNameGeneration(DisplayNameGenerator.ReplaceUnderscores.class)
class GenericToolParameterBindingTest {

  private final ObjectMapper mapper = new ObjectMapper();

  public record Item(String name) {}

  public record Box<T>(T value) {}

  public record FirstName(String name) {}

  public static class GenericTools {
    @McpTool(name = "first-of-list")
    public FirstName firstOfList(List<Item> items) {
      return new FirstName(items.get(0).name());
    }

    @McpTool(name = "boxed")
    public FirstName boxed(@McpToolParams Box<Item> box) {
      return new FirstName(box.value().name());
    }
  }

  private McpToolsService service() {
    var generator = new DefaultMethodSchemaGenerator(mapper, SchemaVersion.DRAFT_2020_12);
    var target = new GenericTools();
    var handlers =
        MethodUtils.getMethodsListWithAnnotation(GenericTools.class, McpTool.class).stream()
            .map(
                m ->
                    CallToolHandlers.build(
                        target,
                        m,
                        new CallToolHandlers.BuildParams(
                            generator, mapper, List.of(), s -> s, false)))
            .toList();
    var elicitationEngine =
        new MrtrElicitationEngine(
            RequestStateCodec.withEphemeralKey(RequestStateCodec.DEFAULT_TTL, new ObjectMapper()),
            new ObjectMapper());
    return new McpToolsService(handlers, mapper, elicitationEngine);
  }

  private CallToolResult call(String tool, ObjectNode arguments) {
    return (CallToolResult)
        service().callTool(new CallToolRequestParams(tool, arguments, null, null, null));
  }

  @Test
  void binds_list_parameter_elements_to_their_declared_type() {
    var arguments = mapper.createObjectNode();
    arguments.putArray("items").addObject().put("name", "first");

    var result = call("first-of-list", arguments);

    assertThat(result.isError()).isNull();
    assertThat(result.structuredContent().get("name").asString()).isEqualTo("first");
  }

  @Test
  void binds_generic_mcp_tool_params_record_to_its_type_argument() {
    var arguments = mapper.createObjectNode();
    arguments.putObject("value").put("name", "boxed");

    var result = call("boxed", arguments);

    assertThat(result.isError()).isNull();
    assertThat(result.structuredContent().get("name").asString()).isEqualTo("boxed");
  }
}
