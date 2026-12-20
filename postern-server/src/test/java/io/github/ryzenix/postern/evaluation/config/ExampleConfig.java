package io.github.ryzenix.postern.evaluation.config;

/** The example flag config from the project plan, shared by the config tests. */
final class ExampleConfig {

    static final String JSON = """
            {
              "enabled": true,
              "offVariation": "off",
              "rules": [
                {
                  "id": "r1",
                  "description": "Pro users in India",
                  "conditions": {
                    "all": [
                      { "attribute": "country", "operator": "IN", "values": ["IN"] },
                      { "attribute": "plan", "operator": "EQUALS", "values": ["pro"] }
                    ]
                  },
                  "serve": { "variation": "on" }
                },
                {
                  "id": "r2",
                  "description": "20% of app version 2.1.0 or newer",
                  "conditions": {
                    "all": [
                      { "attribute": "appVersion", "operator": "SEMVER_GTE", "values": ["2.1.0"] }
                    ]
                  },
                  "serve": {
                    "rollout": {
                      "splits": [
                        { "variation": "on", "weight": 2000 },
                        { "variation": "off", "weight": 8000 }
                      ]
                    }
                  }
                }
              ],
              "fallthrough": { "variation": "off" }
            }
            """;

    private ExampleConfig() {}
}