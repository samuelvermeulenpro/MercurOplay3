package fr.svpro.radiomercure.titres;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import fr.svpro.radiomercure.R;

/**
 * Tracks of one day, after the website's list: a show header each time the show changes,
 * then time · artist / title (· album) rows. The newest entry can carry an "En cours" badge.
 */
public class TitresAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int TYPE_SHOW = 0;
    private static final int TYPE_TITRE = 1;

    /** Either a show name (String) or a {@link Titre}. */
    private final List<Object> rows = new ArrayList<>();
    private Titre nowPlaying;

    /**
     * @param titres     tracks to show, newest first
     * @param nowPlaying entry to badge "En cours" (the newest one of today), or null
     */
    public void submit(List<Titre> titres, Titre nowPlaying) {
        this.nowPlaying = nowPlaying;
        rows.clear();
        String show = null;
        for (Titre t : titres) {
            if (!t.emission.isEmpty() && !t.emission.equals(show)) rows.add(t.emission);
            show = t.emission;
            rows.add(t);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position) instanceof Titre ? TYPE_TITRE : TYPE_SHOW;
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_SHOW) {
            return new ShowHolder(inflater.inflate(R.layout.item_titre_show, parent, false));
        }
        return new TitreHolder(inflater.inflate(R.layout.item_titre, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Object row = rows.get(position);
        if (holder instanceof ShowHolder) {
            ((ShowHolder) holder).textShow.setText((String) row);
        } else {
            ((TitreHolder) holder).bind((Titre) row, row == nowPlaying);
        }
    }

    static final class ShowHolder extends RecyclerView.ViewHolder {
        final TextView textShow;

        ShowHolder(@NonNull View itemView) {
            super(itemView);
            textShow = itemView.findViewById(R.id.textShow);
        }
    }

    static final class TitreHolder extends RecyclerView.ViewHolder {
        final TextView textTime;
        final TextView textArtist;
        final TextView textTitle;
        final TextView textAlbum;
        final TextView badgeNow;

        TitreHolder(@NonNull View itemView) {
            super(itemView);
            textTime = itemView.findViewById(R.id.textTime);
            textArtist = itemView.findViewById(R.id.textArtist);
            textTitle = itemView.findViewById(R.id.textTitle);
            textAlbum = itemView.findViewById(R.id.textAlbum);
            badgeNow = itemView.findViewById(R.id.badgeNow);
        }

        void bind(Titre t, boolean now) {
            textTime.setText(t.heure);
            // Jingles and teasers come without an artist: their title takes the bold line.
            boolean noArtist = t.artiste.isEmpty();
            textArtist.setText(noArtist ? t.titre : t.artiste);
            textTitle.setText(t.titre);
            textTitle.setVisibility(noArtist || t.titre.isEmpty() ? View.GONE : View.VISIBLE);
            textAlbum.setText(t.album);
            textAlbum.setVisibility(t.album.isEmpty() ? View.GONE : View.VISIBLE);
            badgeNow.setVisibility(now ? View.VISIBLE : View.GONE);
        }
    }
}
