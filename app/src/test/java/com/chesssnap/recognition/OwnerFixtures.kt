package com.chesssnap.recognition

import com.chesssnap.core.Fen
import com.chesssnap.core.Position
import java.io.File
import org.json.JSONObject

/** What kind of board an owner fixture is: a photograph of a Physical board, or a Digital board's screenshot. */
internal enum class FixtureKind(val reportKind: BoardKind) {
    PHOTOGRAPH(BoardKind.PHOTOGRAPH),
    SCREENSHOT(BoardKind.DIGITAL),
}

/**
 * What a fixture's provenance permits.
 *
 * [Permitted] cannot be built without the written permission it rests on, so a board marked for training
 * always says what permission allows it: the type is the rule, not a note beside it.
 */
internal sealed interface TrainingPermission {

    /** Measured, never trained on; measurement is recorded as measurement. */
    data object MeasurementOnly : TrainingPermission

    /** Training is permitted, under the written permission recorded as [writtenPermission]. */
    data class Permitted(val writtenPermission: String) : TrainingPermission
}

/** Who supplied a fixture, how it reached the repository, and what it was supplied under (ADR-0018). */
internal data class Provenance(
    val takenBy: String,
    val suppliedVia: String,
    val permission: String,
    val training: TrainingPermission,
    val trainingNote: String,
)

/** Who labelled a fixture's expected FEN, when, and whether the owner has approved it. */
internal data class Label(
    val labelledBy: String,
    val labelledOn: String,
    val approvedByOwner: Boolean,
    val note: String,
)

/** The owner's piece set, recorded with the set it is measured on: the app's own artwork, pinned by bytes. */
internal data class PieceSet(
    val name: String,
    val suppliedBy: String,
    val suppliedVia: String,
    val recordedIn: File,
    val files: Map<String, String>,
)

/**
 * One board in the owner's fixture set.
 *
 * [outline] is the Board's corners in the picture when the owner set them with Adjust, as the owner
 * dragged them; it is absent when the Recogniser's own outline reads the board. A fixture that carries
 * an outline is measured inside it, because that is the read its owner gets (ADR-0016).
 */
internal data class OwnerFixture(
    val id: String,
    val kind: FixtureKind,
    val file: File,
    val sha256: String,
    val expected: Position,
    val shows: String,
    val provenance: Provenance,
    val label: Label,
    val outline: BoardQuad?,
)

/**
 * The owner's fixture set: the owner's own boards, each traceable to who supplied it, what it shows, what
 * permission it was supplied under, and the expected FEN we labelled and the owner approved (#42).
 *
 * The set lives in `tools/owner-fixtures/manifest.json` rather than in the spike's manifest, because a
 * fixture's provenance is the difference between a board that may be measured and one that may be trained
 * on (ADR-0018). `trainable` is the only door to training data, and only a fixture whose provenance
 * records written permission for training passes it: a measurement-only board — the default, and every
 * board in the set today — is measured and never trained on.
 */
internal object OwnerFixtures {

    /** The repository the manifest's paths are relative to: a fixture's file, and the piece set's files. */
    private val root: File = File(
        requireNotNull(System.getProperty("repository.root")) { "repository.root is set by :app's build" },
    )

    private val manifest: JSONObject by lazy {
        val directory = File(
            requireNotNull(System.getProperty("owner.fixtures.dir")) {
                "owner.fixtures.dir is set by :app's build"
            },
        )
        JSONObject(File(directory, "manifest.json").readText())
    }

    /** The owner's piece set, recorded alongside the boards it is measured on. */
    val pieceSet: PieceSet by lazy {
        val set = manifest.getJSONObject("piece_set")
        val files = set.getJSONObject("files")
        PieceSet(
            name = set.getString("name"),
            suppliedBy = set.getString("supplied_by"),
            suppliedVia = set.getString("supplied_via"),
            recordedIn = File(root, set.getString("recorded_in")),
            files = files.keys().asSequence().associateWith { files.getString(it) },
        )
    }

    /** Every board the owner supplied, as the manifest records it. */
    val all: List<OwnerFixture> by lazy {
        val fixtures = manifest.getJSONArray("fixtures")
        (0 until fixtures.length()).map { index -> fixtureOf(fixtures.getJSONObject(index)) }
    }

    /** What the set still waits on: the owner's boards, screenshots and approval that are not here yet. */
    val stillAwaited: List<String> by lazy {
        val awaited = manifest.getJSONArray("still_awaited")
        (0 until awaited.length()).map { awaited.getString(it) }
    }

    /**
     * The orientation the set's expected FENs are labelled in: the Recogniser proposes it, and every board
     * in the set has to read as it to be scored against the FEN at all.
     */
    val orientation: Orientation by lazy {
        when (val orientation = manifest.getString("orientation")) {
            "WHITE_AT_BOTTOM" -> Orientation.WHITE_AT_BOTTOM
            "WHITE_AT_TOP" -> Orientation.WHITE_AT_TOP
            else -> error("the owner's set names an unknown orientation $orientation")
        }
    }

    /**
     * The fixtures a model may be trained on: only those whose provenance records written permission.
     *
     * Nothing in the repository trains on fixtures today; this is the one list a training tool may read,
     * so a measurement-only board — or a third party's board with no written permission on file — cannot
     * become training data by accident.
     */
    val trainable: List<OwnerFixture>
        get() = all.filter { fixture ->
            val training = fixture.provenance.training
            training is TrainingPermission.Permitted && training.writtenPermission.isNotBlank()
        }

    fun byId(id: String): OwnerFixture =
        all.firstOrNull { it.id == id } ?: error("the owner's set has no fixture $id")

    private fun fixtureOf(fixture: JSONObject): OwnerFixture {
        val provenance = fixture.getJSONObject("provenance")
        val label = fixture.getJSONObject("label")
        return OwnerFixture(
            id = fixture.getString("id"),
            kind = when (val kind = fixture.getString("kind")) {
                "photograph" -> FixtureKind.PHOTOGRAPH
                "screenshot" -> FixtureKind.SCREENSHOT
                else -> error("${fixture.getString("id")}: unknown fixture kind $kind")
            },
            file = File(root, fixture.getString("file")),
            sha256 = fixture.getString("sha256"),
            expected = Fen.parse(fixture.getString("fen")),
            shows = fixture.getString("shows"),
            provenance = Provenance(
                takenBy = provenance.getString("taken_by"),
                suppliedVia = provenance.getString("supplied_via"),
                permission = provenance.getString("permission"),
                training = when (val training = provenance.getString("training")) {
                    "measurement-only" -> TrainingPermission.MeasurementOnly
                    "permitted" -> TrainingPermission.Permitted(
                        writtenPermission = provenance.optString("written_permission").also { permission ->
                            require(permission.isNotBlank()) {
                                "${fixture.getString("id")}: training is permitted, so the written permission " +
                                    "has to be recorded in provenance.written_permission"
                            }
                        },
                    )
                    else -> error("${fixture.getString("id")}: unknown training permission $training")
                },
                trainingNote = provenance.getString("training_note"),
            ),
            label = Label(
                labelledBy = label.getString("labelled_by"),
                labelledOn = label.getString("labelled_on"),
                approvedByOwner = label.getBoolean("approved_by_owner"),
                note = label.getString("note"),
            ),
            outline = if (fixture.isNull("outline")) null else outlineOf(fixture.getJSONObject("outline")),
        )
    }

    private fun outlineOf(outline: JSONObject): BoardQuad {
        val corners = outline.getJSONObject("corners")
        fun point(name: String): PhotoPoint {
            val corner = corners.getJSONObject(name)
            return PhotoPoint(corner.getDouble("x").toFloat(), corner.getDouble("y").toFloat())
        }
        return BoardQuad(
            topLeft = point("top_left"),
            topRight = point("top_right"),
            bottomRight = point("bottom_right"),
            bottomLeft = point("bottom_left"),
        )
    }
}
