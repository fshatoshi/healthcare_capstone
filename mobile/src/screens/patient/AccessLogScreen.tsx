import React, { useCallback, useEffect, useState } from 'react';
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

interface AccessLogEntry {
  id: string;
  seq: number;
  actorId: string;
  actorRole: string;
  action: string;
  detail: string;
  timestamp: string;
}

interface ChainVerification {
  valid: boolean;
  totalEntries: number;
  brokenAtSeq: number[];
}

const ACTION_LABELS: Record<string, string> = {
  READ_RECORDS: 'Dossier consulte',
  AI_ANALYSIS: 'Analyse IA',
  EXPORT: 'Export',
  ASSIGN_DOCTOR: 'Medecin assigne',
  READ_MESSAGES: 'Messagerie lue',
  DOCUMENT_ACCESS: 'Acces document',
};

const ACTION_ICON: Record<string, any> = {
  READ_RECORDS: 'folder-open-outline',
  AI_ANALYSIS: 'pulse-outline',
  EXPORT: 'download-outline',
  ASSIGN_DOCTOR: 'person-add-outline',
  READ_MESSAGES: 'chatbubble-ellipses-outline',
  DOCUMENT_ACCESS: 'document-outline',
};

export const AccessLogScreen: React.FC<{ navigation: any }> = ({ navigation }) => {
  const [entries, setEntries] = useState<AccessLogEntry[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [verif, setVerif] = useState<ChainVerification | null>(null);
  const [verifying, setVerifying] = useState(false);

  const load = useCallback(async () => {
    setError(null);
    try {
      const res = await apiService.get<AccessLogEntry[]>('/api/v1/patient/access-log');
      setEntries(res.data || []);
    } catch (e) {
      setError("Impossible de charger le journal d'acces.");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const verify = async () => {
    setVerifying(true);
    setError(null);
    try {
      const res = await apiService.get<ChainVerification>('/api/v1/patient/access-log/verify');
      setVerif(res.data);
    } catch (e) {
      setVerif(null);
      setError("La verification d'integrite a echoue.");
    } finally {
      setVerifying(false);
    }
  };

  const fmt = (iso: string) => {
    const d = new Date(iso);
    if (isNaN(d.getTime())) return iso;
    return d.toLocaleString('fr-FR', {
      day: '2-digit',
      month: 'short',
      hour: '2-digit',
      minute: '2-digit',
    });
  };

  const ok = verif?.valid;

  return (
    <SafeAreaView style={styles.container} edges={['top']}>
      <StatusBar barStyle="light-content" backgroundColor={colors.bgPrimary} />

      <View style={styles.header}>
        <TouchableOpacity
          onPress={() => navigation.goBack()}
          hitSlop={{ top: 10, bottom: 10, left: 10, right: 10 }}
        >
          <Ionicons name="chevron-back" size={24} color={colors.textPrimary} />
        </TouchableOpacity>
        <Text style={styles.headerTitle}>Journal d'acces</Text>
        <View style={{ width: 24 }} />
      </View>

      <ScrollView
        contentContainerStyle={styles.scroll}
        showsVerticalScrollIndicator={false}
        refreshControl={
          <RefreshControl
            refreshing={loading && entries.length > 0}
            onRefresh={load}
            tintColor={colors.gold}
          />
        }
      >
        <Text style={styles.desc}>
          Qui a accede a votre dossier, quand et pour quoi. Chaque entree est chainee par empreinte
          SHA-256 : toute modification du journal devient detectable.
        </Text>

        <TouchableOpacity
          style={styles.verifyBtn}
          onPress={verify}
          activeOpacity={0.85}
          disabled={verifying}
        >
          {verifying ? (
            <ActivityIndicator color={colors.textDark} />
          ) : (
            <>
              <Ionicons name="shield-checkmark-outline" size={18} color={colors.textDark} />
              <Text style={styles.verifyText}>Verifier l'integrite</Text>
            </>
          )}
        </TouchableOpacity>

        {verif && (
          <View
            style={[
              styles.badge,
              {
                backgroundColor: (ok ? colors.success : colors.danger) + '22',
                borderColor: ok ? colors.success : colors.danger,
              },
            ]}
          >
            <Ionicons
              name={ok ? 'checkmark-circle' : 'alert-circle'}
              size={20}
              color={ok ? colors.success : colors.danger}
            />
            <Text style={[styles.badgeText, { color: ok ? colors.success : colors.danger }]}>
              {ok
                ? `Integrite verifiee (${verif.totalEntries} entrees)`
                : `Chaine alteree aux rangs ${verif.brokenAtSeq.join(', ')}`}
            </Text>
          </View>
        )}

        {error && <Text style={styles.error}>{error}</Text>}

        {loading && entries.length === 0 && (
          <ActivityIndicator style={{ marginTop: 40 }} color={colors.gold} />
        )}

        {!loading && entries.length === 0 && !error && (
          <View style={styles.empty}>
            <Ionicons name="lock-closed-outline" size={40} color={colors.gold + '44'} />
            <Text style={styles.emptyText}>Aucun acces enregistre pour le moment.</Text>
          </View>
        )}

        {entries.map((e) => (
          <View key={e.id || String(e.seq)} style={styles.entry}>
            <View style={styles.entryIcon}>
              <Ionicons name={ACTION_ICON[e.action] || 'ellipse-outline'} size={20} color={colors.gold} />
            </View>
            <View style={{ flex: 1 }}>
              <Text style={styles.entryAction}>{ACTION_LABELS[e.action] || e.action}</Text>
              <Text style={styles.entryMeta}>
                {e.actorRole}
                {e.detail ? ` · ${e.detail}` : ''}
              </Text>
            </View>
            <Text style={styles.entryTime}>{fmt(e.timestamp)}</Text>
          </View>
        ))}

        <View style={{ height: 80 }} />
      </ScrollView>
    </SafeAreaView>
  );
};

const styles = StyleSheet.create({
  container: { flex: 1, backgroundColor: colors.bgPrimary },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: 20,
    paddingVertical: 16,
    borderBottomWidth: 1,
    borderBottomColor: '#1A9B6C22',
  },
  headerTitle: { ...typography.h4, color: colors.textPrimary },
  scroll: { padding: 20 },
  desc: { ...typography.bodySmall, color: colors.textMuted, lineHeight: 20, marginBottom: 20 },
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
    marginBottom: 18,
  },
  badgeText: { ...typography.bodySmall, flex: 1, fontFamily: 'Inter_600SemiBold' },
  error: { ...typography.bodySmall, color: colors.danger, marginBottom: 14 },
  empty: { alignItems: 'center', padding: 40, gap: 12 },
  emptyText: { ...typography.body, color: colors.textMuted, textAlign: 'center' },
  entry: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    backgroundColor: colors.bgCard,
    borderRadius: radius.md,
    padding: 14,
    marginBottom: 10,
    borderWidth: 1,
    borderColor: '#1A9B6C22',
  },
  entryIcon: {
    width: 40,
    height: 40,
    borderRadius: 20,
    backgroundColor: colors.gold + '18',
    alignItems: 'center',
    justifyContent: 'center',
  },
  entryAction: { ...typography.body, color: colors.textPrimary, fontFamily: 'Inter_600SemiBold' },
  entryMeta: { ...typography.bodyXSmall, color: colors.textMuted, marginTop: 2 },
  entryTime: { ...typography.bodyXSmall, color: colors.textMuted },
});
