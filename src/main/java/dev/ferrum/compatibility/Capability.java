package dev.ferrum.compatibility;

public enum Capability {
    CHUNK_RENDER("chunk.render"),
    SHAPES_QUERY("shapes.query"),
    BIOME_QUERY("biome.query"),
    CHUNK_LIGHT("chunk.light"),
    ENTITY_SIMULATION("simulation.entity"),
    FLUID_SIMULATION("simulation.fluid"),
    MEMORY_DEDUP("memory.dedup"),
    SHADER_PIPELINE("shader.pipeline"),
    IMMEDIATE_RENDER("render.immediate"),
    ENTITY_CULLING("render.entityCulling"),
    ASYNC_CHUNK_IO("chunk.async");

    private final String id;

    Capability(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }
}
