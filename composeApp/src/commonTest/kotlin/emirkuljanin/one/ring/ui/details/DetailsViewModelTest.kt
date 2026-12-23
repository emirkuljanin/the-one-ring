package emirkuljanin.one.ring.ui.details

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.domain.model.Sex
import emirkuljanin.one.ring.core.settings.UserDetails
import emirkuljanin.one.ring.core.testing.FIXTURE_TODAY
import emirkuljanin.one.ring.core.testing.FakeUserDetailsStore
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DetailsViewModelTest {
    private val stored = UserDetails(Sex.Male, birthYear = 1985, weightKg = 72.5)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(store: FakeUserDetailsStore) = DetailsViewModel(store) { FIXTURE_TODAY }

    private fun DetailsViewModel.form() = assertIs<DetailsUiState.Form>(state.value)

    private fun DetailsViewModel.type(weight: String, birthYear: String) {
        typeWeight(weight)
        typeBirthYear(birthYear)
        pickSex(Sex.Female)
    }

    @Test
    fun savesOnceEverythingIsFilledIn() {
        val store = FakeUserDetailsStore()
        val vm = viewModel(store)
        assertEquals(DetailsUiState.Form(), vm.form())

        vm.typeWeight("72,46")
        vm.typeBirthYear(" 1985")
        assertFalse(vm.form().canSave, "no answer for sex yet")
        vm.pickSex(Sex.Unspecified)
        assertTrue(vm.form().canSave)
        vm.save()

        assertEquals(DetailsUiState.Done, vm.state.value)
        assertEquals(UserDetails(Sex.Unspecified, birthYear = 1985, weightKg = 72.5), store.details.value)
    }

    @Test
    fun implausibleNumbersAreExplainedAndNotSaved() {
        val store = FakeUserDetailsStore()
        val vm = viewModel(store)

        for ((weight, birthYear) in listOf("725" to "85", "NaN" to "2020", "-70" to "1900", "7 0" to "x")) {
            vm.type(weight, birthYear)
            vm.save()
            assertEquals("Between 30 and 250 kg", vm.form().weightProblem?.english(), weight)
            assertEquals("Between 1916 and 2016", vm.form().birthYearProblem?.english(), birthYear)
        }
        vm.typeWeight("72")
        assertNull(vm.form().weightProblem, "typing clears the message")
        vm.save()
        assertNull(vm.form().weightProblem)
        assertNull(store.details.value)
    }

    @Test
    fun savedDetailsAreShownAndCanBeRemoved() {
        val store = FakeUserDetailsStore(stored)
        val vm = viewModel(store)
        assertEquals(DetailsUiState.Form("72.5", "1985", Sex.Male, isStored = true), vm.form())
        assertEquals(
            "72",
            assertIs<DetailsUiState.Form>(
                viewModel(FakeUserDetailsStore(stored.copy(weightKg = 72.0))).state.value,
            ).weight,
        )

        vm.remove()

        assertEquals(DetailsUiState.Done, vm.state.value)
        assertNull(store.details.value)
    }

    @Test
    fun storageProblemsKeepWhatWasTyped() {
        val store = FakeUserDetailsStore(stored, problem = RingError.Internal("disk"))
        val vm = viewModel(store)
        assertEquals("Couldn't read your saved details. Saving replaces them", vm.form().problem?.english())

        vm.type("60", "1990")
        vm.save()
        assertEquals("Couldn't save your details: try again", vm.form().problem?.english())
        assertEquals("60", vm.form().weight)
        assertTrue(vm.form().canSave)

        store.problem = null
        vm.save()
        assertEquals(DetailsUiState.Done, vm.state.value)
        assertEquals(60.0, store.details.value?.weightKg)
    }

    @Test
    fun theStatePrintsNothingPersonal() {
        assertEquals("Form(redacted)", "${DetailsPreviewData.stored}")
    }
}
