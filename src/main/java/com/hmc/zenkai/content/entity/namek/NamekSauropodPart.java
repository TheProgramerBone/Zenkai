package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.HitboxPart;

/** Cuello o cabeza del saurópodo: el cuello sale dos bloques por delante del torso. La cría tiene sus propias medidas. */
public class NamekSauropodPart extends HitboxPart<NamekSauropodEntity> {
    private final float babyWidth, babyHeight, babyForward, babyUp;

    NamekSauropodPart(NamekSauropodEntity parent, float width, float height, float forward, float up,
                      float babyWidth, float babyHeight, float babyForward, float babyUp) {
        super(parent, width, height, forward, up);
        this.babyWidth = babyWidth;
        this.babyHeight = babyHeight;
        this.babyForward = babyForward;
        this.babyUp = babyUp;
        refreshDimensions();
    }

    @Override
    protected float partWidth() { return getParent().isBaby() ? babyWidth : super.partWidth(); }

    @Override
    protected float partHeight() { return getParent().isBaby() ? babyHeight : super.partHeight(); }

    @Override
    protected float partForward() { return getParent().isBaby() ? babyForward : super.partForward(); }

    @Override
    protected float partUp() { return getParent().isBaby() ? babyUp : super.partUp(); }
}
