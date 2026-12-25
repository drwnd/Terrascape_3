package core.assets.identifiers;

import core.assets.Asset;
import core.assets.AssetGenerator;

public interface AssetIdentifier<ASSET extends Asset> extends AssetGenerator<ASSET> {

    ASSET generateAsset();

}
