import io

SCHEMA_FILES = [
    r"F:\ForgeX\schemas\catalog\compatibility-catalog.schema.json",
    r"F:\ForgeX\schemas\generation\generation-plan.schema.json",
    r"F:\ForgeX\schemas\generation\project-spec.schema.json",
    r"F:\ForgeX\schemas\manifest\provider-manifest.schema.json",
    r"F:\ForgeX\schemas\manifest\template-manifest.schema.json",
    r"F:\ForgeX\backend\forge-core\src\main\resources\schemas\generation\generation-plan.schema.json",
    r"F:\ForgeX\backend\forge-core\src\main\resources\schemas\generation\project-spec.schema.json",
    r"F:\ForgeX\backend\forge-core\src\main\resources\schemas\manifest\provider-manifest.schema.json",
    r"F:\ForgeX\backend\forge-core\src\main\resources\schemas\manifest\template-manifest.schema.json",
]

OLD_BUILD = '"enum": ["maven", "gradle", "npm"]'
NEW_BUILD = '"enum": ["maven", "gradle", "npm", "pip"]'

for path in SCHEMA_FILES:
    with io.open(path, encoding="utf-8", newline="") as handle:
        text = handle.read()
    count = text.count(OLD_BUILD)
    if count:
        text = text.replace(OLD_BUILD, NEW_BUILD)
        with io.open(path, "w", encoding="utf-8", newline="") as handle:
            handle.write(text)
    print(path, "build enum replaced:", count)

# platform.python, mirroring the kotlin block.
ANCHOR_END = '''        "kotlin": {
          "type": "object",
          "additionalProperties": false,
          "required": ["supported", "tested"],
          "description": "Kotlin/JVM toolchain pin for kotlin-* project families (V3.0, ADR-044).",
          "properties": {
            "supported": {
              "type": "array",
              "minItems": 1,
              "items": { "$ref": "#/$defs/versionRange" }
            },
            "tested": {
              "type": "array",
              "minItems": 1,
              "items": { "$ref": "#/$defs/exactVersion" }
            }
          }
        }
      }
    },'''
NEW_BLOCK = '''        "kotlin": {
          "type": "object",
          "additionalProperties": false,
          "required": ["supported", "tested"],
          "description": "Kotlin/JVM toolchain pin for kotlin-* project families (V3.0, ADR-044).",
          "properties": {
            "supported": {
              "type": "array",
              "minItems": 1,
              "items": { "$ref": "#/$defs/versionRange" }
            },
            "tested": {
              "type": "array",
              "minItems": 1,
              "items": { "$ref": "#/$defs/exactVersion" }
            }
          }
        },
        "python": {
          "type": "object",
          "additionalProperties": false,
          "required": ["supported", "tested"],
          "description": "Python toolchain pin for python-* project families (V3.0, ADR-044).",
          "properties": {
            "supported": {
              "type": "array",
              "minItems": 1,
              "items": { "$ref": "#/$defs/versionRange" }
            },
            "tested": {
              "type": "array",
              "minItems": 1,
              "items": { "$ref": "#/$defs/exactVersion" }
            }
          }
        }
      }
    },'''

catalog_paths = [
    r"F:\ForgeX\schemas\catalog\compatibility-catalog.schema.json",
    r"F:\ForgeX\backend\forge-core\src\main\resources\schemas\catalog\compatibility-catalog.schema.json",
]
for path in catalog_paths:
    with io.open(path, encoding="utf-8", newline="") as handle:
        text = handle.read()
    if ANCHOR_END not in text:
        raise SystemExit("kotlin anchor not found in " + path)
    text = text.replace(ANCHOR_END, NEW_BLOCK, 1)
    with io.open(path, "w", encoding="utf-8", newline="") as handle:
        handle.write(text)
    print(path, "platform.python added")
