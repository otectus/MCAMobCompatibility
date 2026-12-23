package dev.otectus.mcamobcompat.destiny;

/** Preferred landing search strategy within a located settlement structure. */
public enum ArrivalStrategy {
    /** Prefer open public paths, plazas, courtyards, or town centers over geometric bounds. */
    PUBLIC_PATH,
    /** Prefer outer entrances, gates, doorways, or dry shore approaches. */
    ENTRANCE,
    /** Prefer verified per-structure anchors transformed by piece rotation and mirroring. */
    ANCHOR
}
