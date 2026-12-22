package com.relay.mdm;

import org.junit.jupiter.api.Test;
import java.util.*;
import static com.relay.mdm.MdmStore.map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductAttributesTest {
    private final ProductAttributes service=new ProductAttributes(mock(MdmStore.class));
    private final ProductAttributes.Catalog catalog=new ProductAttributes.Catalog(
            Map.of("brand",map("id","brand","name","品牌","enabled",true),"material",map("id","material","name","材质","enabled",true)),
            Map.of("oreo",map("id","oreo","name","奥利奥","attributeId","brand","enabled",true),
                    "steel",map("id","steel","name","钢","attributeId","material","enabled",true)));

    @Test void resolvesMultipleAttributesAndOrderIndependentSignature(){
        var selections=List.of(map("attributeId","brand","valueId","oreo"),map("attributeId","material","valueId","steel"));
        var resolved=service.resolve(catalog,map("attributes",selections),null);
        assertEquals("奥利奥",resolved.getFirst().get("valueName"));
        assertEquals(ProductAttributes.signature(resolved),ProductAttributes.signature(resolved.reversed()));
    }
    @Test void rejectsDuplicateOrMismatchedAttributeValues(){
        assertThrows(MdmException.class,()->service.resolve(catalog,map("attributes",List.of(map("attributeId","material","valueId","oreo"))),null));
        assertThrows(MdmException.class,()->service.resolve(catalog,map("attributes",List.of(map("attributeId","brand","valueId","oreo"),map("attributeId","brand","valueId","oreo"))),null));
    }
    @Test void configuresAttributeTypesWithoutSelectingOrChangingSkuValues(){
        var historical = List.of(map("attributeId","brand","valueId","oreo"));
        var old = map("attributes",historical);
        var input = map("attributeTypeIds",List.of("material","brand"));

        assertEquals(List.of("material","brand"),service.resolveTypes(catalog,input,List.of("brand"),historical));
        assertEquals(historical.getFirst().get("valueId"),service.resolve(catalog,input,old).getFirst().get("valueId"));
        assertEquals(List.of(),service.resolveTypes(catalog,map("attributeTypeIds",List.of()),List.of("brand"),historical));
        assertTrue(service.resolve(catalog,input,null).isEmpty());
    }

    @Test void rejectsDuplicateTypeIdsAndAttributeValuesAsTypes(){
        assertThrows(MdmException.class,()->service.resolveTypes(catalog,map("attributeTypeIds",List.of("brand","brand")),List.of(),List.of()));
        assertThrows(MdmException.class,()->service.resolveTypes(catalog,map("attributeTypeIds",List.of("oreo")),List.of(),List.of()));
    }

    @Test void distinguishesImageBytesFromAnArbitraryFile(){
        assertEquals("image/png",ProductImages.imageType(new byte[]{(byte)0x89,'P','N','G',13,10,26,10}));
        assertThrows(MdmException.class,()->ProductImages.imageType("not an image".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
}