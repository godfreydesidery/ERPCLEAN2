import '../core/api/api_client.dart';
import '../core/api/api_exception.dart';
import '../core/json.dart';
import '../models/pharmacy.dart';

/// Pharmacy reads and writes (ERP ADR-0087).
class PharmacyService {
  PharmacyService(this._api);
  final ApiClient _api;

  /// The company's rule, or null from a server without pharmacy rules.
  Future<PharmacyPolicy?> policy(String companyId) async {
    try {
      return PharmacyPolicy.fromJson(
          asMap(await _api.get('/pharmacy/policy', query: {'companyId': companyId})));
    } on ApiException catch (e) {
      if (e.isNotFound || e.isForbidden || e.statusCode == 405) return null;
      rethrow;
    }
  }

  Future<List<EqualMedicine>> equals(String productUid) async => asList(
      await _api.get('/pharmacy/medicines/product/uid/$productUid/equals'),
      EqualMedicine.fromJson);

  Future<List<Patient>> patients(String companyId, String q) async => asList(
      await _api.get('/pharmacy/patients', query: {'companyId': companyId, 'q': q, 'size': 20}),
      Patient.fromJson);

  Future<Patient> createPatient(Map<String, dynamic> body) async =>
      Patient.fromJson(asMap(await _api.post('/pharmacy/patients', body: body)));

  Future<List<Prescription>> prescriptions(String companyId, {String? q}) async => asList(
      await _api.get('/pharmacy/prescriptions', query: {'companyId': companyId, 'q': q, 'size': 20}),
      Prescription.fromJson);

  Future<Prescription> prescription(String uid) async =>
      Prescription.fromJson(asMap(await _api.get('/pharmacy/prescriptions/uid/$uid')));

  Future<Prescription> createPrescription(Map<String, dynamic> body) async =>
      Prescription.fromJson(asMap(await _api.post('/pharmacy/prescriptions', body: body)));
}
