package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.HitboxPart;

/** Cabeza o cola del pez gigante: la caja de la entidad es solo el centro del cuerpo y el pez mide tres bloques. */
public class NamekFishPart extends HitboxPart<NamekFishEntity> {
    NamekFishPart(NamekFishEntity parent, float width, float height, float forward) {
        super(parent, width, height, forward, 0F);
    }

    @Override
    protected float partScale() { return getParent().getScale() * getParent().getAgeScale(); }
}
