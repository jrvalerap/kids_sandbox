package com.petpal.app.ui.skins

import com.petpal.app.resources.Res
import com.petpal.shared.skins.PetCatalog
import com.petpal.shared.skins.PetCatalogParser
import org.jetbrains.compose.resources.ExperimentalResourceApi

/** Carga el catálogo de aspectos desde los recursos multiplataforma (composeResources/files/pets). */
@OptIn(ExperimentalResourceApi::class)
suspend fun loadPetCatalog(onProblem: (String) -> Unit = {}): PetCatalog =
    PetCatalogParser.load(readFile = { name -> Res.readBytes("files/pets/$name").decodeToString() }, onProblem = onProblem)
