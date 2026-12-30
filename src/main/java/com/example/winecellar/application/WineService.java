package com.example.winecellar.application;

import com.example.winecellar.domain.User.UserId;
import com.example.winecellar.domain.Wine;
import com.example.winecellar.domain.Wine.WineId;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Service
public class WineService {

    private final WineRepository wineRepository;

    public WineService(WineRepository wineRepository) {
        this.wineRepository = wineRepository;
    }

    /**
     * Tar INTE emot owner - anropande kod (WineController) ansvarar för
     * att redan ha satt rätt ägare på `wine` innan save: `.owner(...)`
     * för ett nytt vin, eller oförändrat (via `existing.toBuilder()`)
     * för en redigering. Se WINE-13/CLAUDE.md.
     */
    public Wine save(Wine wine) {
        return wineRepository.save(wine);
    }

    public List<Wine> listWines(UserId owner) {
        return wineRepository.findAllByOwner(owner);
    }

    /**
     * Orkestrerar sök-/filter-/sorteringsvyn - körs i applikationslagret
     * (inte i WineController) eftersom Gherkin-scenarierna testar mot det
     * här lagret, inte mot HTTP (se README:s arbetsprocess). Tre steg i
     * ordning: (1) baslista - antingen samtliga viner eller ett
     * fritextsökresultat, (2) filtrera baslistan på facetterna, (3)
     * sortera. Sorteringen appliceras alltid sist och skriver alltså över
     * den rankordning en fritextsökning eventuellt gav - se README:s
     * "Filtrering, sökning och sortering" för den medvetna avvägningen
     * (ingen separat "Relevans"-sortering byggd ännu).
     */
    public List<Wine> search(SearchCriteria criteria, UserId owner) {
        List<Wine> baseList = criteria.searchTerm() == null || criteria.searchTerm().isBlank()
                ? wineRepository.findAllByOwner(owner)
                : wineRepository.searchByOwner(criteria.searchTerm(), owner);
        List<Wine> result = baseList.stream()
                .filter(wine -> criteria.wineTypes().isEmpty() || criteria.wineTypes().contains(wine.wineType()))
                .filter(wine -> criteria.countries().isEmpty() || criteria.countries().contains(wine.country()))
                .filter(wine -> criteria.regions().isEmpty() || criteria.regions().contains(wine.region()))
                .filter(wine -> criteria.subregions().isEmpty() || criteria.subregions().contains(wine.subregion()))
                .filter(wine -> criteria.tags().isEmpty() || wine.tags().stream().anyMatch(criteria.tags()::contains))
                .filter(wine -> criteria.names().isEmpty() || criteria.names().contains(wine.name().trim()))
                .filter(wine -> wine.quantity() >= criteria.minQuantity())
                .collect(Collectors.toCollection(ArrayList::new));
        result.sort(criteria.sortField().comparator(criteria.sortDirection()));
        return result;
    }

    /**
     * Land->region->underregion-trädet för filterpanelens kryssrutor -
     * härlett fräscht från samtliga viner (statiska facetter, oavsett
     * aktivt filter, se README:s "Filtrering, sökning och sortering").
     * Ingen uppslagstabell - land/region/underregion är fri text på Wine
     * (se CLAUDE.md), så trädet byggs om vid varje anrop istället för att
     * lagras. TreeMap/TreeSet ger alfabetisk ordning på alla tre nivåer
     * utan extra sorteringssteg. Viner utan land (tillåtet sedan namn
     * blev det enda obligatoriska fältet, se CLAUDE.md) hoppas över helt
     * - TreeMap tillåter inte en null-nyckel, och ett vin utan land kan
     * ändå inte placeras i något land-/regiongren i trädet.
     */
    public List<OriginNode> originTree(UserId owner) {
        Map<String, Map<String, Set<String>>> byCountryAndRegion = new TreeMap<>();
        for (Wine wine : wineRepository.findAllByOwner(owner)) {
            if (wine.country() == null) {
                continue;
            }
            Map<String, Set<String>> byRegion =
                    byCountryAndRegion.computeIfAbsent(wine.country(), k -> new TreeMap<>());
            if (wine.region() != null) {
                Set<String> subregions =
                        byRegion.computeIfAbsent(wine.region(), k -> new TreeSet<>());
                if (wine.subregion() != null) {
                    subregions.add(wine.subregion());
                }
            }
        }

        List<OriginNode> tree = new ArrayList<>();
        for (Map.Entry<String, Map<String, Set<String>>> countryEntry : byCountryAndRegion.entrySet()) {
            List<OriginNode> regionNodes = new ArrayList<>();
            for (Map.Entry<String, Set<String>> regionEntry : countryEntry.getValue().entrySet()) {
                List<OriginNode> subregionNodes = regionEntry.getValue().stream()
                        .map(subregion -> new OriginNode(subregion, List.of()))
                        .toList();
                regionNodes.add(new OriginNode(regionEntry.getKey(), subregionNodes));
            }
            tree.add(new OriginNode(countryEntry.getKey(), regionNodes));
        }
        return tree;
    }

    /**
     * Distinkta taggar bland samtliga av ägarens viner (WINE-51) -
     * härlett fräscht vid varje anrop, precis som originTree() ovan (ingen
     * uppslagstabell, taggar är fri text, se CLAUDE.md). Används både av
     * filterpanelens kryssrutor (vinkallare.html) och av
     * vinformulärets `<datalist>`-autocomplete (vin-formular.html). Redan
     * alfabetiskt, skiftlägesokänsligt sorterad - Wine.tags() är alltid
     * en skiftlägesokänslig TreeSet (se Wine.Builder), och samma
     * ordning används här för att slå ihop och deduplicera utan ett
     * extra sorteringssteg.
     */
    public List<String> distinctTags(UserId owner) {
        Set<String> allTags = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Wine wine : wineRepository.findAllByOwner(owner)) {
            allTags.addAll(wine.tags());
        }
        return List.copyOf(allTags);
    }

    public Optional<Wine> findById(WineId id, UserId owner) {
        return wineRepository.findByIdAndOwner(id, owner);
    }

    /**
     * No-op (inte ett fel) om vinet inte finns eller inte tillhör
     * `owner` - samma "bete sig som att vinet inte fanns"-princip som
     * WINE-14 kräver för dataisolering, utan att controllern behöver
     * skilja på "fanns inte" och "fanns men var inte din". Returnerar det
     * borttagna vinet (tomt om inget togs bort), för auditloggen (WINE-60).
     */
    public Optional<Wine> removeWine(WineId id, UserId owner) {
        Optional<Wine> existing = wineRepository.findByIdAndOwner(id, owner);
        existing.ifPresent(wine -> wineRepository.deleteById(id));
        return existing;
    }

    /**
     * Hittar en möjlig/fullständig dubblett bland redan sparade viner, se
     * Wine.matchesIdentityOf(...)/hasCompleteIdentity() och WINE-6. Linjär
     * genomsökning av samtliga viner, precis som findAll()/originTree()
     * redan gör - samlingens storlek gör det inte värt en särskild fråga.
     */
    public DuplicateCheck checkForDuplicate(Wine candidate, UserId owner) {
        for (Wine existing : wineRepository.findAllByOwner(owner)) {
            if (candidate.matchesIdentityOf(existing)) {
                return candidate.hasCompleteIdentity()
                        ? new DuplicateCheck.FullDuplicate(existing)
                        : new DuplicateCheck.PartialDuplicate(existing);
            }
        }
        return new DuplicateCheck.NoDuplicate();
    }

    /**
     * Ökar antalet flaskor på ett redan sparat vin med 1 - används av
     * dubblettvarningens "öka antal istället"-val (WINE-6). Tunn wrapper
     * runt increaseQuantityBy(...) - oförändrat beteende för den UI:n.
     */
    public Wine increaseQuantity(WineId id, UserId owner) {
        return increaseQuantityBy(id, owner, 1);
    }

    /**
     * Ökar antalet flaskor på ett redan sparat vin med `amount` - används
     * av bulkimportens "öka antal"-dubblettstrategi (WINE-25), där varje
     * importerad rad kan representera fler än en flaska. Att tidigare
     * återanvända increaseQuantity(...) (som alltid lade till exakt 1)
     * för bulkimporten gav fel sluttal - se WINE-28/ADR 0016.
     */
    public Wine increaseQuantityBy(WineId id, UserId owner, int amount) {
        Wine existing = wineRepository.findByIdAndOwner(id, owner)
                .orElseThrow(() -> new IllegalArgumentException("Inget vin med id " + id));
        return wineRepository.save(existing.withQuantity(existing.quantity() + amount));
    }
}
