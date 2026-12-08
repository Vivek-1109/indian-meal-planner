package com.indianmealplanner.ingredient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.indianmealplanner.ingredient.model.BaseUnit;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientAlias;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.ingredient.repository.IngredientAliasRepository;
import com.indianmealplanner.ingredient.repository.IngredientRepository;
import com.indianmealplanner.ingredient.service.AliasResolutionService;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AliasResolutionServiceTest {

    @Mock
    private IngredientRepository ingredientRepository;

    @Mock
    private IngredientAliasRepository aliasRepository;

    private AliasResolutionService service;

    @BeforeEach
    void setUp() {
        service = new AliasResolutionService(ingredientRepository, aliasRepository);
    }

    @Test
    void resolvesCanonicalAndAliasNamesCaseInsensitively() throws Exception {
        Ingredient cumin = createIngredient(1L, "cumin seeds");
        when(ingredientRepository.findByName("cumin seeds")).thenReturn(Optional.of(cumin));
        when(ingredientRepository.findByName("jeera")).thenReturn(Optional.empty());
        when(aliasRepository.findAllByAliasWithIngredient("jeera"))
                .thenReturn(List.of(new IngredientAlias(cumin, "jeera", "hi")));

        assertThat(service.resolve(" Cumin Seeds ")).contains(cumin);
        assertThat(service.resolve("JEERA")).contains(cumin);
    }

    @Test
    void refusesAmbiguousAliasMappedToDifferentIngredients() throws Exception {
        Ingredient ingA = createIngredient(1L, "coriander leaves");
        Ingredient ingB = createIngredient(2L, "coriander seeds");
        when(ingredientRepository.findByName("dhania")).thenReturn(Optional.empty());
        when(aliasRepository.findAllByAliasWithIngredient("dhania")).thenReturn(List.of(
                new IngredientAlias(ingA, "dhania", "hi"),
                new IngredientAlias(ingB, "dhania", "en")));

        assertThat(service.resolve("dhania")).isEmpty();
    }

    private static Ingredient createIngredient(Long id, String name) throws Exception {
        Ingredient ing = new Ingredient(
                name, IngredientCategory.SPICE_HERB, BaseUnit.GRAM, null, (short) 100, true, false, null, List.of(), true);
        Field idField = Ingredient.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(ing, id);
        return ing;
    }
}

