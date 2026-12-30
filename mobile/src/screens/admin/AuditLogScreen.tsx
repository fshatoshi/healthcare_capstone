import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  View,
  Text,
  StyleSheet,
  TouchableOpacity,
  ScrollView,
  StatusBar,
  ActivityIndicator,
  RefreshControl,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Ionicons } from '@expo/vector-icons';
import { colors, typography, radius } from '../../theme';
import apiService from '../../services/apiService';

type View_ = 'ALL' | 'ACTIVITY' | 'SECURITY' | 'OPERATIONAL';
type Actor = 'ALL' | 'PATIENT' | 'DOCTOR' | 'ADMIN' | 'SYSTEM' | 'ANONYMOUS';

interface AuditEvent {
  id: string;
  seq: number;
  timestamp: string;
  category: 'ACTIVITY' | 'SECURITY';
  outcome: 'SUCCESS' | 'DENIED' | 'FAILED' | 'ERROR';
  requestId: string | null;
  actorId: string;
  actorRole: string;
  action: string;
  status: number;
  ip: string | null;
  durationMs: number;
  details: Record<string, string> | null;
}

interface EventPage {
  events: AuditEvent[];
  actorNames: Record<string, string>;
  total: number;
}

interface OperationalLog {
  id: string;
  timestamp: string;
  level: 'INFO' | 'WARN' | 'ERROR';
  component: string;
  event: string;
  requestId: string | null;
  detail: string | null;
  durationMs: number | null;
}

interface Summary {
  events: number;
  loginFailures: number;
  denied: number;
  aiDecisions: number;
  aiFallbacks: number;
  operationalErrors: number;
}

interface Verification {
  valid: boolean;
  totalEntries: number;
  brokenAtSeq: number[];
  truncated: boolean;
}

/** Ligne affichée, commune aux événements et aux logs opérationnels. */
interface Row {
  key: string;
  title: string;
  meta: string;
  timestamp: string;
  icon: string;
  color: string;
  extra: [string, string][];
}

const PAGE_SIZE = 30;

const VIEWS: { key: View_; label: string }[] = [
  { key: 'ALL', label: 'Tout' },
  { key: 'ACTIVITY', label: 'Activité' },
  { key: 'SECURITY', label: 'Sécurité' },
  { key: 'OPERATIONAL', label: 'Opérationnel' },
];

const ACTORS: { key: Actor; label: string }[] = [
  { key: 'ALL', label: 'Tous' },
  { key: 'PATIENT', label: 'Patients' },
  { key: 'DOCTOR', label: 'Médecins' },
  { key: 'ADMIN', label: 'Admins' },
  { key: 'SYSTEM', label: 'IA' },
  { key: 'ANONYMOUS', label: 'Non connectés' },
];

const ROLE_LABELS: Record<string, string> = {
  PATIENT: 'Patient',
  DOCTOR: 'Médecin',
  ADMIN: 'Admin',
  SYSTEM: 'IA',
  ANONYMOUS: 'Non connecté',
};

const LABELS: Record<string, string> = {
  LOGIN: 'Connexion',
  REGISTER: 'Inscription',
  RATE_LIMITED: 'Trop de requêtes, bloqué',
  ANONYMOUS_FLOOD: 'Inondation de requêtes',
  AI_DECISION: "Décision de l'IA",
  AI_FALLBACK: 'IA indisponible, repli',
  REQUEST_AI_ANALYSIS: 'Analyse IA demandée',
  READ_AI_HISTORY: 'Historique IA consulté',
  READ_OWN_RECORDS: 'Ses mesures consultées',
  READ_OWN_DOCTOR: 'Son médecin consulté',
  READ_OWN_DOCUMENTS: 'Ses documents consultés',
  READ_RECORDS: 'Dossier patient consulté',
  ADD_RECORD: 'Mesure ajoutée',
  UPLOAD_DOCUMENT: 'Document envoyé',
  IMPORT_EHR: 'Dossier importé',
  READ_EHR_RESULT: 'Import consulté',
  CONFIRM_EHR: 'Import confirmé',
  READ_MESSAGES: 'Messagerie lue',
  SEND_MESSAGE: 'Message envoyé',
  SEND_VOICE_MESSAGE: 'Message vocal envoyé',
  LIST_PATIENTS: 'Liste des patients consultée',
  ASSIGN_DOCTOR: 'Médecin assigné',
  READ_ACCESS_LOG: "Journal d'accès consulté",
  VERIFY_ACCESS_LOG: "Journal d'accès vérifié",
  READ_ANOMALIES: 'Anomalies consultées',
  READ_AUDIT_LOG: 'Journal global consulté',
  READ_OPERATIONAL_LOG: 'Logs opérationnels consultés',
  READ_AUDIT_SUMMARY: 'Résumé consulté',
  VERIFY_AUDIT_LOG: 'Journal global vérifié',
  VERIFY_AI_DECISION: 'Décision IA vérifiée',
  STARTED: 'Démarrage du backend',
  AI_AVAILABLE: 'Service IA disponible',
  AI_UNAVAILABLE: 'Service IA indisponible',
  PREDICTION_FAILED: 'Échec de prédiction IA',
  SLOW_REQUEST: 'Requête lente',
};

const OUTCOME_LABELS: Record<string, string> = {
  SUCCESS: 'Réussi',
  DENIED: 'Refusé',
  FAILED: 'Échec',
  ERROR: 'Erreur',
};

const eventToRow = (e: AuditEvent, names: Record<string, string>): Row => {
  const role = ROLE_LABELS[e.actorRole] || e.actorRole;
  const name = names[e.actorId];
  const bad = e.outcome !== 'SUCCESS';
  return {
    key: `e${e.seq}`,
    title: LABELS[e.action] || e.action,
    meta: [name ? `${name} (${role})` : role, OUTCOME_LABELS[e.outcome] || e.outcome].join(' · '),
    timestamp: e.timestamp,
    icon:
      e.actorRole === 'SYSTEM'
        ? 'pulse-outline'
        : bad
          ? 'alert-circle-outline'
          : e.category === 'SECURITY'
            ? 'shield-checkmark-outline'
            : 'person-outline',
    color: bad ? colors.danger : e.category === 'SECURITY' ? colors.info : colors.gold,
    extra: [
      ['Rang', String(e.seq)],
      ...(e.status ? ([['Statut HTTP', String(e.status)]] as [string, string][]) : []),
      ...(e.ip ? ([['IP', e.ip]] as [string, string][]) : []),
      ['Durée', `${e.durationMs} ms`],
      ...(e.requestId ? ([['Requête', e.requestId]] as [string, string][]) : []),
      ...Object.entries(e.details || {}),
    ],
  };
};

const operationalToRow = (o: OperationalLog): Row => ({
  key: `o${o.id}`,
  title: LABELS[o.event] || o.event,
  meta: o.component,
  timestamp: o.timestamp,
  icon: o.level === 'INFO' ? 'server-outline' : 'warning-outline',
  color: o.level === 'ERROR' ? colors.danger : o.level === 'WARN' ? colors.warning : colors.gold,
  extra: [
    ['Niveau', o.level],
    ...(o.detail ? ([['Détail', o.detail]] as [string, string][]) : []),
    ...(o.durationMs != null ? ([['Durée', `${o.durationMs} ms`]] as [string, string][]) : []),
    ...(o.requestId ? ([['Requête', o.requestId]] as [string, string][]) : []),
  ],
});

const fmt = (iso: string) => {
  const d = new Date(iso);
  if (isNaN(d.getTime())) return iso;
  return d.toLocaleString('fr-FR', { day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit' });
};

export const AuditLogScreen: React.FC = () => {
  const [view, setView] = useState<View_>('ALL');
  const [actor, setActor] = useState<Actor>('ALL');
  const [rows, setRows] = useState<Row[]>([]);
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [open, setOpen] = useState<string | null>(null);
  const [summary, setSummary] = useState<Summary | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [verif, setVerif] = useState<Verification | null>(null);
  const [verifying, setVerifying] = useState(false);

  // Si l'utilisateur change vite de filtre, seule la dernière réponse compte.
  const lastRequest = useRef(0);

  const loadPage = useCallback(
    async (n: number) => {
      const id = ++lastRequest.current;
      setLoading(true);
      setError(null);
      try {
        let next: Row[];
        if (view === 'OPERATIONAL') {
          const res = await apiService.get<OperationalLog[]>(
            `/api/v1/admin/audit/operational?page=${n}&size=${PAGE_SIZE}`,
          );
          next = (res.data || []).map(operationalToRow);
        } else {
          const filters =
            (view === 'ALL' ? '' : `&category=${view}`) + (actor === 'ALL' ? '' : `&actorRole=${actor}`);
          const res = await apiService.get<EventPage>(
            `/api/v1/admin/audit/events?page=${n}&size=${PAGE_SIZE}${filters}`,
          );
          next = res.data.events.map((e) => eventToRow(e, res.data.actorNames || {}));
        }
        if (id !== lastRequest.current) return;
        setHasMore(next.length === PAGE_SIZE);
        setPage(n);
        // De nouveaux événements décalent les pages : on écarte les doublons.
        setRows((prev) => {
          if (n === 0) return next;
          const seen = new Set(prev.map((r) => r.key));
          return [...prev, ...next.filter((r) => !seen.has(r.key))];
        });
      } catch (e) {
        if (id === lastRequest.current) setError('Impossible de charger le journal.');
      } finally {
        if (id === lastRequest.current) setLoading(false);
      }
    },
    [view, actor],
  );

  const loadSummary = useCallback(async () => {
    try {
      const res = await apiService.get<Summary>('/api/v1/admin/audit/summary');
      setSummary(res.data);
    } catch (e) {
      setSummary(null);
    }
  }, []);

  useEffect(() => {
    setRows([]);
    setOpen(null);
    loadPage(0);
  }, [loadPage]);

  useEffect(() => {
    loadSummary();
  }, [loadSummary]);

  const verify = async () => {
    setVerifying(true);
    setVerif(null);
    setError(null);
    try {
      const res = await apiService.get<Verification>('/api/v1/admin/audit/verify');
      setVerif(res.data);
    } catch (e) {
      setError("La vérification d'intégrité a échoué.");
    } finally {
      setVerifying(false);
    }
  };

  const verifColor = verif?.valid ? colors.success : colors.danger;
  const verifText = !verif
    ? ''
    : verif.valid
      ? `Journal intact (${verif.totalEntries} événements)`
      : verif.brokenAtSeq.length > 0
        ? `Journal altéré aux rangs ${verif.brokenAtSeq.slice(0, 5).join(', ')}`
        : 'Journal altéré : des événements ont été effacés à la fin';

  const chips = <T extends string>(
    items: { key: T; label: string }[],
    value: T,
    onChange: (v: T) => void,
  ) => (
    <ScrollView
      horizontal
      showsHorizontalScrollIndicator={false}
      style={styles.chipScroll}
      contentContainerStyle={styles.chipRow}
    >
      {items.map((i) => (
        <TouchableOpacity
          key={i.key}
          style={[styles.chip, value === i.key && styles.chipActive]}
          onPress={() => onChange(i.key)}
        >
          <Text style={[styles.chipText, value === i.key && styles.chipTextActive]}>{i.label}</Text>
        </TouchableOpacity>
      ))}
    </ScrollView>
  );

  const stats: [string, number, string][] = summary
    ? [
        ['Événements', summary.events, colors.gold],
        ['Connexions refusées', summary.loginFailures, colors.danger],
        ["Décisions de l'IA", summary.aiDecisions, colors.info],
        ['Erreurs techniques', summary.operationalErrors, colors.warning],
      ]
    : [];

  return (
    <SafeAreaView style={styles.container} edges={['top']}>
      <StatusBar barStyle="light-content" backgroundColor={colors.bgPrimary} />

      <View style={styles.header}>
        <Text style={styles.headerTitle}>Journal global</Text>
      </View>

      <ScrollView
        contentContainerStyle={styles.scroll}
        showsVerticalScrollIndicator={false}
        refreshControl={
          <RefreshControl
            refreshing={loading && rows.length > 0 && page === 0}
            onRefresh={() => {
              loadPage(0);
              loadSummary();
            }}
            tintColor={colors.gold}
          />
        }
      >
        {summary && (
          <>
            <Text style={styles.caption}>Dernières 24 heures</Text>
            <View style={styles.stats}>
              {stats.map(([label, value, color]) => (
                <View key={label} style={styles.stat}>
                  <Text style={[styles.statValue, { color }]}>{value}</Text>
                  <Text style={styles.statLabel}>{label}</Text>
                </View>
              ))}
            </View>
          </>
        )}

        <TouchableOpacity style={styles.verifyBtn} onPress={verify} activeOpacity={0.85} disabled={verifying}>
          {verifying ? (
            <ActivityIndicator color={colors.textDark} />
          ) : (
            <>
              <Ionicons name="shield-checkmark-outline" size={18} color={colors.textDark} />
              <Text style={styles.verifyText}>Vérifier l'intégrité</Text>
            </>
          )}
        </TouchableOpacity>

        {verif && (
          <View style={[styles.badge, { backgroundColor: verifColor + '22', borderColor: verifColor }]}>
            <Ionicons name={verif.valid ? 'checkmark-circle' : 'alert-circle'} size={20} color={verifColor} />
            <Text style={[styles.badgeText, { color: verifColor }]}>{verifText}</Text>
          </View>
        )}

        {chips(VIEWS, view, setView)}
        {view !== 'OPERATIONAL' && chips(ACTORS, actor, setActor)}

        {error && <Text style={styles.error}>{error}</Text>}

        {loading && rows.length === 0 && <ActivityIndicator style={{ marginTop: 40 }} color={colors.gold} />}

        {!loading && rows.length === 0 && !error && (
          <Text style={styles.empty}>Aucun événement pour ce filtre.</Text>
        )}

        {rows.map((r) => (
          <TouchableOpacity
            key={r.key}
            style={styles.entry}
            activeOpacity={0.8}
            onPress={() => setOpen(open === r.key ? null : r.key)}
          >
            <View style={styles.entryTop}>
              <View style={[styles.entryIcon, { backgroundColor: r.color + '18' }]}>
                <Ionicons name={r.icon as any} size={20} color={r.color} />
              </View>
              <View style={{ flex: 1 }}>
                <Text style={styles.entryTitle}>{r.title}</Text>
                <Text style={styles.entryMeta}>{r.meta}</Text>
              </View>
              <Text style={styles.entryTime}>{fmt(r.timestamp)}</Text>
            </View>
            {open === r.key && (
              <View style={styles.extra}>
                {r.extra.map(([k, v]) => (
                  <Text key={k} style={styles.extraText} selectable>
                    <Text style={styles.extraKey}>{k} : </Text>
                    {v}
                  </Text>
                ))}
              </View>
            )}
          </TouchableOpacity>
        ))}

        {hasMore && (
          <TouchableOpacity style={styles.more} onPress={() => loadPage(page + 1)} disabled={loading}>
            <Text style={styles.moreText}>{loading ? 'Chargement...' : 'Afficher plus'}</Text>
          </TouchableOpacity>
        )}

        <View style={{ height: 100 }} />
      </ScrollView>
    </SafeAreaView>
  );
};

const styles = StyleSheet.create({
  container: { flex: 1, backgroundColor: colors.bgPrimary },
  header: {
    paddingHorizontal: 20,
    paddingVertical: 16,
    borderBottomWidth: 1,
    borderBottomColor: '#1A9B6C22',
  },
  headerTitle: { ...typography.h3, color: colors.textPrimary },
  scroll: { padding: 20 },
  caption: { ...typography.bodySmall, color: colors.textMuted, marginBottom: 10 },
  stats: { flexDirection: 'row', flexWrap: 'wrap', gap: 10, marginBottom: 16 },
  stat: {
    width: '48%',
    backgroundColor: colors.bgCard,
    borderRadius: radius.md,
    padding: 14,
    borderWidth: 1,
    borderColor: '#1A9B6C22',
  },
  statValue: { ...typography.metric, fontSize: 24 },
  statLabel: { ...typography.bodyXSmall, color: colors.textMuted, marginTop: 2 },
  verifyBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 8,
    backgroundColor: colors.gold,
    borderRadius: radius.md,
    paddingVertical: 13,
    marginBottom: 14,
  },
  verifyText: { ...typography.label, color: colors.textDark, fontFamily: 'Inter_700Bold' },
  badge: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    borderWidth: 1,
    borderRadius: radius.md,
    padding: 14,
    marginBottom: 14,
  },
  badgeText: { ...typography.bodySmall, flex: 1, fontFamily: 'Inter_600SemiBold' },
  chipScroll: { marginHorizontal: -20, marginBottom: 10 },
  chipRow: { paddingHorizontal: 20, gap: 8 },
  chip: {
    paddingHorizontal: 14,
    paddingVertical: 8,
    borderRadius: 999,
    borderWidth: 1,
    borderColor: '#1A9B6C33',
  },
  chipActive: { backgroundColor: colors.gold, borderColor: colors.gold },
  chipText: { ...typography.bodySmall, color: colors.textMuted },
  chipTextActive: { color: colors.textDark, fontFamily: 'Inter_600SemiBold' },
  error: { ...typography.bodySmall, color: colors.danger, marginVertical: 10 },
  empty: { ...typography.body, color: colors.textMuted, textAlign: 'center', marginTop: 40 },
  entry: {
    backgroundColor: colors.bgCard,
    borderRadius: radius.md,
    padding: 14,
    marginTop: 10,
    borderWidth: 1,
    borderColor: '#1A9B6C22',
  },
  entryTop: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  entryIcon: { width: 40, height: 40, borderRadius: 20, alignItems: 'center', justifyContent: 'center' },
  entryTitle: { ...typography.body, color: colors.textPrimary, fontFamily: 'Inter_600SemiBold' },
  entryMeta: { ...typography.bodyXSmall, color: colors.textMuted, marginTop: 2 },
  entryTime: { ...typography.bodyXSmall, color: colors.textMuted },
  extra: { marginTop: 12, paddingTop: 10, borderTopWidth: 1, borderTopColor: '#1A9B6C22', gap: 4 },
  extraText: { ...typography.bodyXSmall, color: colors.textMuted },
  extraKey: { color: colors.textPrimary },
  more: { alignItems: 'center', paddingVertical: 16 },
  moreText: { ...typography.bodySmall, color: colors.gold, fontFamily: 'Inter_600SemiBold' },
});
