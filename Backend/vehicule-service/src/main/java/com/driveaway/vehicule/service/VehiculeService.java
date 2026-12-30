package com.driveaway.vehicule.service;

import com.driveaway.vehicule.dto.VehiculeRequest;
import com.driveaway.vehicule.dto.VehiculeResponse;
import com.driveaway.vehicule.exception.ConflictException;
import com.driveaway.vehicule.exception.ResourceNotFoundException;
import com.driveaway.vehicule.mapper.VehiculeMapper;
import com.driveaway.vehicule.model.Categorie;
import com.driveaway.vehicule.model.Vehicule;
import com.driveaway.vehicule.producer.VehiculeProducer;
import com.driveaway.vehicule.repository.CategorieRepository;
import com.driveaway.vehicule.repository.VehiculeRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@Transactional
public class VehiculeService {

    private final VehiculeRepository vehiculeRepository;
    private final CategorieRepository categorieRepository;
    private final VehiculeProducer vehiculeProducer;

    public VehiculeService(VehiculeRepository vehiculeRepository,
                           CategorieRepository categorieRepository,
                           VehiculeProducer vehiculeProducer) {
        this.vehiculeRepository = vehiculeRepository;
        this.categorieRepository = categorieRepository;
        this.vehiculeProducer = vehiculeProducer;
    }

    // ==================== CRUD ====================

    @Transactional(readOnly = true)
    public List<VehiculeResponse> findAll() {
        return vehiculeRepository.findAll().stream()
                .map(VehiculeMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<VehiculeResponse> findFiltered(
            String q,
            Long idCategorie,
            Long idAgence,
            Long idPointRetrait,
            String statut,
            String marque,
            Integer anneeMin,
            Integer anneeMax,
            Integer kmMax,
            Integer prixMax,
            String sortBy,
            String direction) {
        String term = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        String brand = marque == null ? "" : marque.trim();
        String statusFilter = statut == null ? "" : statut.trim();
        boolean desc = "desc".equalsIgnoreCase(direction);

        Stream<Vehicule> stream = vehiculeRepository.findAll().stream()
                .filter(v -> term.isEmpty() || matchesTerm(v, term))
                .filter(v -> idCategorie == null || (v.getCategorie() != null && Objects.equals(v.getCategorie().getIdCategorie(), idCategorie)))
                .filter(v -> idAgence == null || Objects.equals(v.getIdAgence(), idAgence))
                .filter(v -> idPointRetrait == null || Objects.equals(v.getIdPointRetrait(), idPointRetrait))
                .filter(v -> statusFilter.isEmpty() || statusFilter.equalsIgnoreCase(v.getStatut()))
                .filter(v -> brand.isEmpty() || (v.getMarque() != null && v.getMarque().equalsIgnoreCase(brand)))
                .filter(v -> anneeMin == null || (v.getAnnee() != null && v.getAnnee() >= anneeMin))
                .filter(v -> anneeMax == null || (v.getAnnee() != null && v.getAnnee() <= anneeMax))
                .filter(v -> kmMax == null || (v.getKilometrage() != null && v.getKilometrage() <= kmMax))
                .filter(v -> prixMax == null || (v.getPrixJournalier() != null && v.getPrixJournalier() <= prixMax));

        Comparator<Vehicule> comparator = resolveComparator(sortBy);
        if (desc) {
            comparator = comparator.reversed();
        }
        return stream.sorted(comparator).map(VehiculeMapper::toResponse).toList();
    }

    private boolean matchesTerm(Vehicule v, String term) {
        return Stream.of(
                        v.getMarque(),
                        v.getModele(),
                        v.getImmatriculation(),
                        v.getStatut(),
                        v.getCategorie() != null ? v.getCategorie().getNom() : null,
                        v.getAnnee() != null ? String.valueOf(v.getAnnee()) : null,
                        v.getKilometrage() != null ? String.valueOf(v.getKilometrage()) : null,
                        v.getPrixJournalier() != null ? String.valueOf(v.getPrixJournalier()) : null)
                .filter(Objects::nonNull)
                .anyMatch(s -> s.toLowerCase(Locale.ROOT).contains(term));
    }

    private Comparator<Vehicule> resolveComparator(String sortBy) {
        String key = sortBy == null ? "idVehicule" : sortBy.trim().toLowerCase(Locale.ROOT);
        return switch (key) {
            case "marque" -> Comparator.comparing(Vehicule::getMarque, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                    .thenComparing(Vehicule::getModele, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "modele" -> Comparator.comparing(Vehicule::getModele, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "immatriculation" -> Comparator.comparing(Vehicule::getImmatriculation, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "annee" -> Comparator.comparing(Vehicule::getAnnee, Comparator.nullsLast(Integer::compareTo));
            case "kilometrage" -> Comparator.comparing(Vehicule::getKilometrage, Comparator.nullsLast(Integer::compareTo));
            case "prix", "prixjournalier" -> Comparator.comparing(Vehicule::getPrixJournalier, Comparator.nullsLast(Integer::compareTo));
            case "statut" -> Comparator.comparing(Vehicule::getStatut, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "categorie" -> Comparator.comparing(
                    v -> v.getCategorie() != null ? v.getCategorie().getNom() : null,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            default -> Comparator.comparing(Vehicule::getIdVehicule, Comparator.nullsLast(Long::compareTo));
        };
    }

    @Transactional(readOnly = true)
    public Page<VehiculeResponse> findPage(Pageable pageable) {
        return vehiculeRepository.findAll(pageable)
                .map(VehiculeMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public VehiculeResponse findById(Long id) {
        return VehiculeMapper.toResponse(getVehicule(id));
    }

    public VehiculeResponse create(VehiculeRequest request) {
        if (vehiculeRepository.existsByImmatriculation(request.immatriculation().trim())) {
            throw new ConflictException("Un véhicule avec l'immatriculation '" + request.immatriculation() + "' existe déjà");
        }
        Categorie categorie = getRequiredCategorie(request.idCategorie());
        Vehicule vehicule = new Vehicule();
        VehiculeMapper.updateEntity(vehicule, request, categorie);
        Vehicule saved = vehiculeRepository.save(vehicule);
        vehiculeProducer.envoyerNotification(
                "Nouveau véhicule disponible : " + saved.getMarque() + " " + saved.getModele()
                        + " (" + saved.getImmatriculation() + ")");
        vehiculeProducer.publierNotificationNouveauVehicule(saved);
        return VehiculeMapper.toResponse(saved);
    }

    public VehiculeResponse update(Long id, VehiculeRequest request) {
        Vehicule vehicule = getVehicule(id);
        if (vehiculeRepository.existsByImmatriculationAndIdVehiculeNot(request.immatriculation().trim(), id)) {
            throw new ConflictException("Un véhicule avec l'immatriculation '" + request.immatriculation() + "' existe déjà");
        }
        Categorie categorie = getRequiredCategorie(request.idCategorie());
        VehiculeMapper.updateEntity(vehicule, request, categorie);
        return VehiculeMapper.toResponse(vehicule);
    }

    public void delete(Long id) {
        Vehicule vehicule = getVehicule(id);
        vehiculeRepository.delete(vehicule);
    }

    // ==================== Search / Filter ====================

    @Transactional(readOnly = true)
    public List<VehiculeResponse> findByStatut(String statut) {
        return vehiculeRepository.findByStatut(statut).stream()
                .map(VehiculeMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<VehiculeResponse> findByCategorie(Long idCategorie) {
        // Also validates category exists
        getRequiredCategorie(idCategorie);
        return vehiculeRepository.findByCategorieIdCategorie(idCategorie).stream()
                .map(VehiculeMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<VehiculeResponse> searchByMarque(String marque) {
        return vehiculeRepository.findByMarqueContainingIgnoreCase(marque).stream()
                .map(VehiculeMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public VehiculeResponse findByImmatriculation(String immatriculation) {
        Vehicule vehicule = vehiculeRepository.findByImmatriculation(immatriculation)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicule with immatriculation " + immatriculation, 0L));
        return VehiculeMapper.toResponse(vehicule);
    }

    @Transactional(readOnly = true)
    public List<VehiculeResponse> findDisponibles() {
        return vehiculeRepository.findByStatut("DISPONIBLE").stream()
                .map(VehiculeMapper::toResponse)
                .toList();
    }

    // ==================== Status & Kilometrage (inter-service) ====================

    public VehiculeResponse updateStatut(Long id, String newStatut) {
        Vehicule vehicule = getVehicule(id);
        vehicule.setStatut(newStatut);
        return VehiculeMapper.toResponse(vehicule);
    }

    public VehiculeResponse updateKilometrage(Long id, Integer newKilometrage) {
        Vehicule vehicule = getVehicule(id);
        vehicule.setKilometrage(newKilometrage);
        return VehiculeMapper.toResponse(vehicule);
    }

    public VehiculeResponse updateLocalisation(Long id, Long idAgence, Long idPointRetrait) {
        Vehicule vehicule = getVehicule(id);
        vehicule.setIdAgence(idAgence);
        vehicule.setIdPointRetrait(idPointRetrait);
        return VehiculeMapper.toResponse(vehicule);
    }

    public VehiculeResponse updateImages(Long id, String images) {
        Vehicule vehicule = getVehicule(id);
        vehicule.setImages(images);
        return VehiculeMapper.toResponse(vehicule);
    }

    public VehiculeResponse appendImages(Long id, List<String> newUrls) {
        Vehicule vehicule = getVehicule(id);
        List<String> combined = new ArrayList<>(vehicule.getImageList());
        for (String url : newUrls) {
            if (url != null && !url.isBlank() && !combined.contains(url)) {
                combined.add(url);
            }
        }
        vehicule.setImages(String.join(", ", combined));
        return VehiculeMapper.toResponse(vehicule);
    }

    public VehiculeResponse removeImage(Long id, String imageUrl) {
        Vehicule vehicule = getVehicule(id);
        List<String> remaining = vehicule.getImageList().stream()
                .filter(u -> !u.equals(imageUrl))
                .toList();
        vehicule.setImages(remaining.isEmpty() ? null : String.join(", ", remaining));
        return VehiculeMapper.toResponse(vehicule);
    }

    // ==================== Statistics ====================

    @Transactional(readOnly = true)
    public Map<String, Long> countByStatut() {
        return vehiculeRepository.findAll().stream()
                .collect(Collectors.groupingBy(Vehicule::getStatut, Collectors.counting()));
    }

    @Transactional(readOnly = true)
    public long countByCategorie(Long idCategorie) {
        return vehiculeRepository.countByCategorieIdCategorie(idCategorie);
    }

    // ==================== Helpers ====================

    Vehicule getVehicule(Long id) {
        return vehiculeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicule", id));
    }

    private Categorie getRequiredCategorie(Long idCategorie) {
        return categorieRepository.findById(idCategorie)
                .orElseThrow(() -> new ResourceNotFoundException("Categorie", idCategorie));
    }
}
